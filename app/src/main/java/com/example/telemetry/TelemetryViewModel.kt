
/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.SensorManager
import android.location.Location
import android.view.Surface
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.telemetry.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.*

class TelemetryViewModel(
    @SuppressLint("StaticFieldLeak") private val context: Context,
    private val sensorSystem: SensorSystem,
    private val carParametersRepository: CarParametersRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TelemetryState())
    val uiState: StateFlow<TelemetryState> = _uiState.asStateFlow()

    private val _profileNames = MutableStateFlow<List<String>>(emptyList())
    val profileNames: StateFlow<List<String>> = _profileNames.asStateFlow()

    private val physicsEngine = VehiclePhysicsEngine()
    private val accelerometerFilter = LowPassFilter()
    private val gravityFilter = LowPassFilter()
    private val orientationFilter = LowPassFilter()

    private var lastLinearAccel: SensorData.Accelerometer? = null
    private var lastTimestamp: Long = 0
    private var lastSaveTime: Long = 0

    private var lastFilteredGravity: SensorData.Accelerometer? = null
    private var lastDeviceRotationMatrix: FloatArray? = null

    private var startLocation: Location? = null
    
    // Buffer for suspension calibration data
    private val identificationBuffer = mutableListOf<SuspensionSample>()
    
    // Warmup counter to stabilize physics on startup
    private var warmupFrames = 0
    private val warmupFrameCount = 10
    
    init {
        val savedParams = carParametersRepository.loadCurrentParameters()
        val savedTripStats = carParametersRepository.loadTripStats()
        val savedTrajectory = carParametersRepository.loadTrajectory()
        val savedCalibration = carParametersRepository.loadCalibration()
        val savedBatteryCharge = carParametersRepository.loadBatteryCharge()
        
        _uiState.update {
            it.copy(
                carParameters = savedParams,
                tripStats = savedTripStats,
                trajectory = savedTrajectory,
                rotationMatrix = savedCalibration,
                batteryChargePercent = savedBatteryCharge
            )
        }
        loadProfileNames()

        accelerometerFilter.setCutoffFrequency(_uiState.value.filterCutoffHz)
        gravityFilter.setCutoffFrequency(1.0f)
        orientationFilter.setCutoffFrequency(2.0f) 
        startListening()
    }

    private fun loadProfileNames() {
        _profileNames.value = carParametersRepository.getProfileNames()
    }

    private fun startListening() {
        val sensorFlow = sensorSystem.getSensorData()
        val locationFlow = sensorSystem.getLocationData()
            .onStart { emit(null) }

        // The sensor/physics pipeline is CPU-heavy (physics + limit polygon). It is pure number
        // crunching with no UI access, so it runs off the main thread; only StateFlow updates cross
        // back, and _uiState is thread-safe.
        viewModelScope.launch(Dispatchers.Default) {
            // NOTE: _uiState is intentionally NOT a combine source. Including it while also
            // mutating it inside the collector created a self-feeding emission loop that
            // recomputed the physics engine continuously on the main thread. The latest state
            // is read via _uiState.value instead, so emissions are driven only by sensors/GPS.
            combine(sensorFlow, locationFlow) { sensorData, location ->
                sensorData to location
            }.collect { (sensorData, location) ->
                val currentState = _uiState.value

                val currentTime = System.nanoTime()
                
                val rawDt = if (lastTimestamp == 0L) 0.0f else (currentTime - lastTimestamp) / 1_000_000_000.0f
                val dt = rawDt.coerceAtMost(0.1f)

                val rawLinear = remapToScreenFrame(sensorData.linearAccel, currentState.screenRotation)
                val rawGravity = remapToScreenFrame(sensorData.gravity, currentState.screenRotation)
                
                val rawRotationMatrix = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(rawRotationMatrix, sensorData.rotationVector)
                val deviceRotationMatrix = FloatArray(9)
                
                when (currentState.screenRotation) {
                    Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(rawRotationMatrix, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, deviceRotationMatrix)
                    Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(rawRotationMatrix, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, deviceRotationMatrix)
                    Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(rawRotationMatrix, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, deviceRotationMatrix)
                    else -> SensorManager.remapCoordinateSystem(rawRotationMatrix, SensorManager.AXIS_X, SensorManager.AXIS_Y, deviceRotationMatrix)
                }
                
                lastDeviceRotationMatrix = deviceRotationMatrix.clone()
                
                val filteredLinear = accelerometerFilter.apply(rawLinear, dt)
                val filteredGravity = gravityFilter.apply(rawGravity, dt)
                
                lastFilteredGravity = filteredGravity

                val calibrationMatrix = currentState.rotationMatrix
                val carLinear = applyRotation(filteredLinear, calibrationMatrix)
                val carGravity = applyRotation(filteredGravity, calibrationMatrix)
                
                val pitchRad = atan2(carGravity.y.toDouble(), carGravity.z.toDouble())
                val pitchDeg = Math.toDegrees(pitchRad).toFloat()
                
                val rollRad = atan2(-carGravity.x.toDouble(), sqrt(carGravity.y*carGravity.y + carGravity.z*carGravity.z).toDouble())
                val rollDeg = Math.toDegrees(rollRad).toFloat()
                
                val carRotationMatrix = multiplyMatrixByTranspose(deviceRotationMatrix, calibrationMatrix)
                val orientationAngles = FloatArray(3)
                SensorManager.getOrientation(carRotationMatrix, orientationAngles)
                val yawDeg = Math.toDegrees(orientationAngles[0].toDouble()).toFloat()

                val currentOrientationDeg = floatArrayOf(yawDeg, pitchDeg, rollDeg)
                val filteredOrientation = orientationFilter.apply(currentOrientationDeg, dt)

                val speed = if (location != null && location.hasSpeed()) location.speed else 0f
                val effectiveSpeed = if (currentState.isTestModeEnabled) currentState.manualSpeedKmh / 3.6f else speed

                // Collect Identification Data
                if (currentState.identificationStep == IdentificationStep.GEOMETRIC_COLLECTING || 
                    currentState.identificationStep == IdentificationStep.PHYSICAL_COLLECTING) {
                    identificationBuffer.add(
                        SuspensionSample(
                            timestampNano = currentTime,
                            longAccel = carLinear.y,
                            latAccel = carLinear.x,
                            pitch = filteredOrientation[1],
                            roll = filteredOrientation[2],
                            speedMs = effectiveSpeed,
                            gravityY = carGravity.y
                        )
                    )
                    
                    // Update sample count in UI stats
                    if (identificationBuffer.size % 10 == 0) {
                         _uiState.update { 
                             it.copy(identificationStats = it.identificationStats.copy(sampleCount = identificationBuffer.size))
                         }
                    }
                }

                var jerk = 0f
                if (lastTimestamp != 0L && lastLinearAccel != null && dt > 0) {
                    val currentMagnitude = carLinear.magnitude()
                    val lastMagnitude = lastLinearAccel!!.magnitude()
                    jerk = (currentMagnitude - lastMagnitude) / dt
                }

                lastLinearAccel = carLinear
                lastTimestamp = currentTime

                var newTrajectory = currentState.trajectory
                val newLaps = currentState.laps
                val newStops = currentState.stops
                val newLapStartTime = currentState.currentLapStartTime

                if (location != null) {
                    if (startLocation == null) {
                        startLocation = location
                    }

                    if (newTrajectory.isEmpty() || distanceBetween(newTrajectory.last(), location) > 5.0) { // Record every 5m
                        newTrajectory = newTrajectory + TrajectoryPoint(
                            x = ((location.longitude - (startLocation?.longitude ?: 0.0)) * 111320.0 * cos(Math.toRadians(location.latitude))).toFloat(),
                            y = ((location.latitude - (startLocation?.latitude ?: 0.0)) * 110540.0).toFloat(),
                            z = location.altitude.toFloat(),
                            speed = location.speed,
                            timestamp = location.time,
                            latAccel = carLinear.x,
                            longAccel = carLinear.y,
                            lat = location.latitude,
                            lon = location.longitude
                        )
                    }
                }

                var isBatteryInRecovery = currentState.isBatteryInRecoveryMode
                val params = currentState.carParameters
                
                if (params.hasInternalCombustionEngine && params.hasElectricMotor) {
                    if (!isBatteryInRecovery && currentState.batteryChargePercent < params.minBatteryChargeForAssistPercent) {
                        isBatteryInRecovery = true
                    } else if (isBatteryInRecovery && currentState.batteryChargePercent > (params.minBatteryChargeForAssistPercent + params.batteryRechargeHysteresisPercent)) {
                        isBatteryInRecovery = false
                    }
                } else {
                    isBatteryInRecovery = false
                }

                val physicsDt = if (warmupFrames < warmupFrameCount) {
                    warmupFrames++
                    0.0f
                } else {
                    dt
                }

                val dynamics = physicsEngine.calculateDynamics(
                    dt = physicsDt,
                    accelKinematic = carLinear,
                    gravitySensorVal = carGravity,
                    speedMs = effectiveSpeed,
                    params = currentState.carParameters,
                    isParkingBrakeEnabled = currentState.isParkingBrakeEnabled,
                    yawDeg = filteredOrientation[0],
                    pitchDeg = filteredOrientation[1],
                    rollDeg = filteredOrientation[2],
                    currentBatteryChargePercent = currentState.batteryChargePercent,
                    isBatteryInRecoveryMode = isBatteryInRecovery,
                    weatherMode = currentState.weatherMode
                )

                val energyConsumedKwh = (dynamics.batteryPowerKw * dt) / 3600f
                val currentCharge = currentState.batteryChargePercent
                val capacity = params.batteryCapacityKwh
                val newCharge = if (capacity > 0) {
                    (currentCharge - (energyConsumedKwh / capacity) * 100f).coerceIn(0f, 100f)
                } else currentCharge

                var currentTripStats = currentState.tripStats
                if (speed > 1.0) { // Moving
                    val dist = speed * dt
                    currentTripStats = currentTripStats.copy(
                        totalDistanceMeters = currentTripStats.totalDistanceMeters + dist,
                        totalMovingTimeSeconds = currentTripStats.totalMovingTimeSeconds + dt,
                        maxSpeedMs = max(currentTripStats.maxSpeedMs, speed)
                    )
                    
                    if (params.hasInternalCombustionEngine) {
                        val fuelLiters = (dynamics.instantFuelRateLitersPerHour * dt) / 3600f
                        currentTripStats = currentTripStats.copy(
                            totalFuelConsumedLiters = currentTripStats.totalFuelConsumedLiters + fuelLiters,
                            totalFuelCostEuros = currentTripStats.totalFuelCostEuros + (fuelLiters * params.fuelPriceEurosPerLiter)
                        )
                    }
                    
                    if (params.hasElectricMotor) {
                        val energyKwh = (dynamics.instantEnergyRateKw * dt) / 3600f
                        currentTripStats = currentTripStats.copy(
                            totalEnergyConsumedKwh = currentTripStats.totalEnergyConsumedKwh + energyKwh,
                            totalEnergyCostEuros = currentTripStats.totalEnergyCostEuros + (energyKwh * params.energyPriceEurosPerKwh)
                        )
                    }
                }
                
                if (System.currentTimeMillis() - lastSaveTime > 10000) {
                    carParametersRepository.saveTripStats(currentTripStats)
                    carParametersRepository.saveTrajectory(newTrajectory)
                    carParametersRepository.saveBatteryCharge(newCharge)
                    lastSaveTime = System.currentTimeMillis()
                }

                _uiState.update {
                    it.copy(
                        lastKnownSpeedMs = speed,
                        acceleration = carLinear,
                        gravity = carGravity,
                        orientation = filteredOrientation,
                        jerkMs3 = jerk,
                        dynamics = dynamics,
                        trajectory = newTrajectory,
                        laps = newLaps,
                        stops = newStops,
                        currentLapStartTime = newLapStartTime,
                        tripStats = currentTripStats,
                        batteryChargePercent = newCharge,
                        isBatteryInRecoveryMode = isBatteryInRecovery
                    )
                }
            }
        }
    }
    
    // Identification Methods
    
    fun startGeometricIdentification() {
        identificationBuffer.clear()
        _uiState.update { 
            it.copy(
                identificationStep = IdentificationStep.GEOMETRIC_COLLECTING,
                identificationStats = it.identificationStats.copy(sampleCount = 0)
            ) 
        }
    }
    
    fun stopGeometricIdentification() {
        _uiState.update { it.copy(identificationStep = IdentificationStep.GEOMETRIC_CALCULATING) }
        
        val samples = identificationBuffer.toList()
        identificationBuffer.clear()
        
        viewModelScope.launch(Dispatchers.Default) {
             val result = IdentificationOptimizer.identifyGeometricParameters(samples, _uiState.value.carParameters)
             withContext(Dispatchers.Main) {
                 updateCarParameters(result.params)
                 _uiState.update { 
                     it.copy(
                         identificationStep = IdentificationStep.NONE,
                         identificationStats = it.identificationStats.copy(
                             lastResultGeometric = result.message,
                             geometricError = result.finalError
                         )
                     )
                 }
                 Toast.makeText(context, "Geometric ID Complete", Toast.LENGTH_SHORT).show()
             }
        }
    }
    
    fun startPhysicalIdentification() {
        identificationBuffer.clear()
        _uiState.update { 
            it.copy(
                identificationStep = IdentificationStep.PHYSICAL_COLLECTING,
                identificationStats = it.identificationStats.copy(sampleCount = 0)
            ) 
        }
    }
    
    fun stopPhysicalIdentification() {
        _uiState.update { it.copy(identificationStep = IdentificationStep.PHYSICAL_CALCULATING) }
        
        val samples = identificationBuffer.toList()
        identificationBuffer.clear()
        
        viewModelScope.launch(Dispatchers.Default) {
             val result = IdentificationOptimizer.identifyPhysicalParameters(samples, _uiState.value.carParameters, physicsEngine)
             withContext(Dispatchers.Main) {
                 updateCarParameters(result.params)
                 _uiState.update { 
                     it.copy(
                         identificationStep = IdentificationStep.NONE,
                         identificationStats = it.identificationStats.copy(
                             lastResultPhysical = result.message,
                             physicalError = result.finalError
                         )
                     )
                 }
                 Toast.makeText(context, "Physical ID Complete", Toast.LENGTH_SHORT).show()
             }
        }
    }

    private fun distanceBetween(p1: TrajectoryPoint, p2: Location): Double {
        val r = 6371e3
        val phi1 = Math.toRadians(p1.lat)
        val phi2 = Math.toRadians(p2.latitude)
        val deltaPhi = Math.toRadians(p2.latitude - p1.lat)
        val deltaLambda = Math.toRadians(p2.longitude - p1.lon)
        val a = sin(deltaPhi / 2) * sin(deltaPhi / 2) +
                cos(phi1) * cos(phi2) *
                sin(deltaLambda / 2) * sin(deltaLambda / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    private fun remapToScreenFrame(vec: SensorData.Accelerometer, rotation: Int): SensorData.Accelerometer {
        return when (rotation) {
            Surface.ROTATION_0 -> SensorData.Accelerometer(vec.x, vec.y, vec.z)
            Surface.ROTATION_90 -> SensorData.Accelerometer(-vec.y, vec.x, vec.z)
            Surface.ROTATION_180 -> SensorData.Accelerometer(-vec.x, -vec.y, vec.z)
            Surface.ROTATION_270 -> SensorData.Accelerometer(vec.y, -vec.x, vec.z)
            else -> vec
        }
    }

    fun setScreenRotation(rotation: Int) {
        _uiState.update { it.copy(screenRotation = rotation) }
    }

    fun calibrateSensors(setPitchOffset: Boolean = true) {
        val lastGravity = lastFilteredGravity ?: return
        val targetGravity = SensorData.Accelerometer(0f, 0f, 9.81f)
        val newCalibrationMatrix = calculateRotationMatrix(lastGravity, targetGravity)
        val deviceRotationMatrix = lastDeviceRotationMatrix ?: floatArrayOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)

        carParametersRepository.saveCalibration(newCalibrationMatrix)
        
        val carRotationMatrix = multiplyMatrixByTranspose(deviceRotationMatrix, newCalibrationMatrix)
        val orientationAngles = FloatArray(3)
        SensorManager.getOrientation(carRotationMatrix, orientationAngles)
        val currentYawDeg = Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
        
        // Reset geometric offsets in CarParameters to zero, as calibration absorbs the static error.
        val currentParams = _uiState.value.carParameters
        val newParams = currentParams.copy(
            pitchOffsetDeg = 0f,
            rollOffsetDeg = 0f
        )
        updateCarParameters(newParams)

        _uiState.update { 
            var updatedState = it.copy(rotationMatrix = newCalibrationMatrix)
            if (setPitchOffset) {
                updatedState = updatedState.copy(
                    pitchOffset = 0f,
                    rollOffset = 0f,
                    yawOffset = currentYawDeg
                )
            }
            updatedState
        }
    }

    private fun applyRotation(accel: SensorData.Accelerometer, matrix: List<Float>): SensorData.Accelerometer {
        if (matrix.size != 9) return accel
        val x = accel.x * matrix[0] + accel.y * matrix[1] + accel.z * matrix[2]
        val y = accel.x * matrix[3] + accel.y * matrix[4] + accel.z * matrix[5]
        val z = accel.x * matrix[6] + accel.y * matrix[7] + accel.z * matrix[8]
        return SensorData.Accelerometer(x, y, z)
    }
    
    private fun calculateRotationMatrix(from: SensorData.Accelerometer, to: SensorData.Accelerometer): List<Float> {
        val magFrom = from.magnitude()
        val magTo = to.magnitude()
        if (magFrom < 0.1f || magTo < 0.1f) return listOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)

        val u = SensorData.Accelerometer(from.x/magFrom, from.y/magFrom, from.z/magFrom)
        val v = SensorData.Accelerometer(to.x/magTo, to.y/magTo, to.z/magTo)

        val dot = u.x * v.x + u.y * v.y + u.z * v.z
        
        if (dot > 0.9999f) return listOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)
        
        val crossX = u.y * v.z - u.z * v.y
        val crossY = u.z * v.x - u.x * v.z
        val crossZ = u.x * v.y - u.y * v.x
        
        val h = 1.0f / (1.0f + dot)
        
        val r00 = dot + h * crossX * crossX
        val r01 = h * crossX * crossY - crossZ
        val r02 = h * crossX * crossZ + crossY
        
        val r10 = h * crossX * crossY + crossZ
        val r11 = dot + h * crossY * crossY
        val r12 = h * crossY * crossZ - crossX
        
        val r20 = h * crossX * crossZ - crossY
        val r21 = h * crossY * crossZ + crossX
        val r22 = dot + h * crossZ * crossZ
        
        return listOf(r00, r01, r02, r10, r11, r12, r20, r21, r22)
    }
    
    private fun multiplyMatrixByTranspose(a: FloatArray, b: List<Float>): FloatArray {
        if (a.size != 9 || b.size != 9) return a
        val c = FloatArray(9)
        c[0] = a[0]*b[0] + a[1]*b[1] + a[2]*b[2]
        c[1] = a[0]*b[3] + a[1]*b[4] + a[2]*b[5]
        c[2] = a[0]*b[6] + a[1]*b[7] + a[2]*b[8]
        c[3] = a[3]*b[0] + a[4]*b[1] + a[5]*b[2]
        c[4] = a[3]*b[3] + a[4]*b[4] + a[5]*b[5]
        c[5] = a[3]*b[6] + a[4]*b[7] + a[5]*b[8]
        c[6] = a[6]*b[0] + a[7]*b[1] + a[8]*b[2]
        c[7] = a[6]*b[3] + a[7]*b[4] + a[8]*b[5]
        c[8] = a[6]*b[6] + a[7]*b[7] + a[8]*b[8]
        return c
    }

    fun updateCarParameters(params: CarParameters) {
        carParametersRepository.saveCurrentParameters(params)
        _uiState.update { it.copy(carParameters = params) }
    }

    fun resetCarParameters() {
        val defaultParams = CarParameters()
        carParametersRepository.saveCurrentParameters(defaultParams)
        _uiState.update { it.copy(carParameters = defaultParams) }
    }

    fun saveProfile(profileName: String) {
        val currentParams = _uiState.value.carParameters
        carParametersRepository.saveProfile(profileName, currentParams)
        loadProfileNames()
    }

    fun loadProfile(profileName: String) {
        val loadedParams = carParametersRepository.loadProfile(profileName)
        if (loadedParams != null) {
            updateCarParameters(loadedParams)
        }
    }
    
    fun deleteProfile(profileName: String) {
        carParametersRepository.deleteProfile(profileName)
        loadProfileNames()
    }

    private fun reCalculateDynamics(state: TelemetryState): TelemetryState {
        val dynamics = physicsEngine.calculateDynamics(
            dt = 0f,
            accelKinematic = state.acceleration,
            gravitySensorVal = state.gravity,
            speedMs = if (state.isTestModeEnabled) state.manualSpeedKmh / 3.6f else state.lastKnownSpeedMs,
            params = state.carParameters,
            isParkingBrakeEnabled = state.isParkingBrakeEnabled,
            yawDeg = state.orientation[0],
            pitchDeg = state.orientation[1],
            rollDeg = state.orientation[2],
            currentBatteryChargePercent = state.batteryChargePercent,
            isBatteryInRecoveryMode = state.isBatteryInRecoveryMode,
            weatherMode = state.weatherMode
        )
        return state.copy(dynamics = dynamics)
    }

    fun setTestMode(enabled: Boolean) {
        _uiState.update { 
            reCalculateDynamics(it.copy(isTestModeEnabled = enabled))
        }
    }

    fun setManualSpeed(speedKmh: Float) {
        _uiState.update { 
            if (it.isTestModeEnabled) {
                reCalculateDynamics(it.copy(manualSpeedKmh = speedKmh))
            } else {
                it.copy(manualSpeedKmh = speedKmh)
            }
        }
    }

    fun setFilterCutoff(hz: Float) {
        if (hz > 0) {
            accelerometerFilter.setCutoffFrequency(hz)
            _uiState.update { it.copy(filterCutoffHz = hz) }
        }
    }

    fun toggleParkingBrake() {
        _uiState.update {
            reCalculateDynamics(it.copy(isParkingBrakeEnabled = !it.isParkingBrakeEnabled))
        }
    }
    
    fun cycleWeatherMode() {
        _uiState.update { state ->
            val nextMode = when (state.weatherMode) {
                WeatherMode.DRY -> WeatherMode.RAIN
                WeatherMode.RAIN -> WeatherMode.ICE
                WeatherMode.ICE -> WeatherMode.DRY
            }
            reCalculateDynamics(state.copy(weatherMode = nextMode))
        }
    }

    fun resetTripStats() {
        carParametersRepository.clearTripStats()
        carParametersRepository.saveTrajectory(emptyList())
        startLocation = null // Clear the starting location for the new trajectory
        _uiState.update { it.copy(
            tripStats = TripStats(startTimestamp = System.currentTimeMillis()),
            trajectory = emptyList(),
            stops = emptyList(),
            laps = emptyList(),
            currentLapStartTime = System.currentTimeMillis()
        ) }
    }
    
    fun updatePois(newPois: List<MapPoi>) {
        _uiState.update { state ->
             val currentIds = state.knownPois.map { it.id }.toHashSet()
             val uniquePois = newPois.filter { !currentIds.contains(it.id) }
             if (uniquePois.isNotEmpty()) {
                 state.copy(knownPois = state.knownPois + uniquePois)
             } else {
                 state
             }
        }
    }
    
    fun togglePoiVisibility() {
        _uiState.update { it.copy(showPois = !it.showPois) }
    }
    
    fun toggleSuspensionCalibration() {
        // This function is now deprecated and its content is moved to the
        // start/stop identification methods
    }
}
