/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.data

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.PI

// Physical parameters of the car
data class CarParameters(
    val name: String = "Opel Corsa Hybrid Yes 2025",
    val massKg: Float = 1300f,
    val driverWeightKg: Float = 60f,
    val weightDistributionFront: Float = 0.60f,
    val cgHeightM: Float = 0.55f,
    val wheelbaseM: Float = 2.54f,
    val trackWidthM: Float = 1.50f,
    val dragCoefficient: Float = 0.29f,
    val frontalAreaM2: Float = 2.15f,
    val tireFrictionCoeff: Float = 1.0f,
    val rollingResistanceCoeff: Float = 0.015f,
    val rollingResistanceSpeedFactor: Float = 0.05f,
    val brakeBiasFront: Float = 0.65f,
    val isBrakeBiasDynamic: Boolean = true,
    val maxRegenTorqueNm: Float = 50f,
    val wheelRadiusM: Float = 0.31f,
    
    // Suspension Parameters
    val suspensionSpringRateNperM: Float = 25000f,
    val suspensionDampingRatio: Float = 0.40f,
    val suspensionRollCenterHeightM: Float = 0.15f,
    
    // Non-Physical Identification Parameters (Sensor Correction)
    val pitchAccelCorrectionFactor: Float = 0f, 
    val rollAccelCorrectionFactor: Float = 0f, 
    val pitchOffsetDeg: Float = 0f, 
    val rollOffsetDeg: Float = 0f, 
    
    // Identification Status Flags
    val isGeometricIdentificationDone: Boolean = false,
    val isPhysicalIdentificationDone: Boolean = false,
    
    // Engine Config
    val hasInternalCombustionEngine: Boolean = true,
    val hasElectricMotor: Boolean = true,

    // Thermal Engine
    val maxPowerHp: Float = 100f,
    val maxTorqueNm: Float = 205f,
    val maxSpeedKmh: Float = 180f,
    
    // Hybrid System parameters
    val batteryCapacityKwh: Float = 0.89f,
    val maxBatteryTorqueNm: Float = 55f,
    val maxBatteryPowerHp: Float = 28f, // ~21 kW
    val minBatteryChargeForAssistPercent: Float = 50.0f,
    val batteryRechargeHysteresisPercent: Float = 30.0f,
    val engineChargingPowerHp: Float = 7.0f,
    
    // Fuel parameters
    val fuelPriceEurosPerLiter: Float = 1.90f,
    val drivetrainEfficiency: Float = 0.85f,
    val engineThermalEfficiency: Float = 0.35f,
    val accessoriesLoadWatts: Float = 1500f,
    val fuelCalorificValueMJperL: Float = 34.2f,
    val energyPriceEurosPerKwh: Float = 0.25f,

    // ADAS Settings
    val adasWarningDistanceThreshold: Float = 15f,
    val adasWarningSpeedThreshold: Float = 10f,
    val adasMaxWorkloadDistance: Float = 100f,
    val adasAudioEnabled: Boolean = true
)

data class WheelState(
    val id: String,
    val verticalLoad: Float,
    val longitudinalForce: Float,
    val lateralForce: Float,
    val frictionLimit: Float,
    val loadRatio: Float,
    val isRegenActive: Boolean = false
)

data class AccelPoint(val x: Float, val y: Float)

data class VehicleDynamicState(
    val speedMs: Float = 0f,
    val currentGear: Int = 1,
    val aeroForce: Float = 0f,
    val rollingResForce: Float = 0f,
    val totalLongitudinalForce: Float = 0f,
    val wheels: List<WheelState> = emptyList(),
    val carLongAccel: Float = 0f, // Kinematic Long Accel
    val carLatAccel: Float = 0f,  // Kinematic Lat Accel
    val carNormalAccel: Float = 0f, // Kinematic Normal Accel (Z-axis)
    val powerHp: Float = 0f,
    val torqueNm: Float = 0f,
    val electricTorqueNm: Float = 0f,
    val wheelAngularVelocityRads: Float = 0f,
    val maxAchievableAccelG: Float = 0f,
    val limitApparentAccelPolygon: List<AccelPoint> = emptyList(),
    val overtakeTimeSeconds: Float = 0f,
    
    // Forces for Visualization (in Newtons)
    val frictionForceLong: Float = 0f,
    val frictionForceLat: Float = 0f,
    val gravityForceLong: Float = 0f,
    val gravityForceLat: Float = 0f,
    val aeroForceLong: Float = 0f,

    // Orientation (Corrected for Road Slope)
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val headingDeg: Float = 0f,
    
    // Suspension (For debug/visualization)
    val suspensionPitchDeg: Float = 0f,
    val suspensionRollDeg: Float = 0f,
    
    // Internal state for suspension model integration
    internal val suspensionPitchRateDegS: Float = 0f,
    internal val suspensionRollRateDegS: Float = 0f,


    // Consumption
    val instantFuelConsumptionL100km: Float = 0f,
    val instantFuelConsumptionLitersPerHour: Float = 0f,
    val instantEnergyConsumptionKwh100km: Float = 0f,
    val instantEnergyConsumptionKwh: Float = 0f,
    
    // Rate values for accumulation
    val instantFuelRateLitersPerHour: Float = 0f,
    val instantEnergyRateKw: Float = 0f,
    
    // Hybrid State
    val batteryPowerKw: Float = 0f, 
    val isBatteryAssisting: Boolean = false,
    val isBatteryRegenerating: Boolean = false,
    val isEngineCharging: Boolean = false
)

class VehiclePhysicsEngine {
    
    // Internal State for Suspension Dynamics (used in full simulation)
    private var currentSuspPitchDeg: Float = 0f
    private var currentSuspPitchRateDegS: Float = 0f
    private var currentSuspRollDeg: Float = 0f
    private var currentSuspRollRateDegS: Float = 0f

    private fun calculateSuspensionStep(
        dt: Float,
        currentPitch: Float,
        currentPitchRate: Float,
        currentRoll: Float,
        currentRollRate: Float,
        carLongAccel: Float,
        carLatAccel: Float,
        speedMs: Float,
        gravityY: Float,
        params: CarParameters
    ): SuspensionState {
        val totalMass = params.massKg + params.driverWeightKg
        
        val rho = 1.225f
        val aeroForceEstimate = 0.5f * rho * params.dragCoefficient * params.frontalAreaM2 * (speedMs * speedMs)
        val approxGradeForce = -totalMass * gravityY
        val rollingResEstimate = params.rollingResistanceCoeff * totalMass * 9.81f
        val powertrainForceEstimate = totalMass * carLongAccel + approxGradeForce + aeroForceEstimate + rollingResEstimate

        val pitchStiffnessNmPerRad = params.suspensionSpringRateNperM * (params.wheelbaseM * params.wheelbaseM)
        val pitchStiffnessNmPerDeg = pitchStiffnessNmPerRad * (PI.toFloat() / 180f)
        val rollStiffnessNmPerRad = 0.5f * params.suspensionSpringRateNperM * (params.trackWidthM * params.trackWidthM) * 1.5f
        val rollStiffnessNmPerDeg = rollStiffnessNmPerRad * (PI.toFloat() / 180f)

        val inertialPitchMomentSusp = totalMass * carLongAccel * (params.cgHeightM - params.suspensionRollCenterHeightM)
        val powertrainReactionMoment = powertrainForceEstimate * params.wheelRadiusM
        val totalPitchTorqueForSuspension = inertialPitchMomentSusp + powertrainReactionMoment
        
        val totalRollMoment = totalMass * carLatAccel * (params.cgHeightM - params.suspensionRollCenterHeightM)
        
        val targetSuspPitchDeg = if (pitchStiffnessNmPerDeg > 0) totalPitchTorqueForSuspension / pitchStiffnessNmPerDeg else 0f
        val targetSuspRollDeg = if (rollStiffnessNmPerDeg > 0) totalRollMoment / rollStiffnessNmPerDeg else 0f

        var newPitch = currentPitch
        var newPitchRate = currentPitchRate
        var newRoll = currentRoll
        var newRollRate = currentRollRate

        if (dt > 0) {
            val pitchInertia = max(1f, totalMass * (params.wheelbaseM * 0.35f) * (params.wheelbaseM * 0.35f))
            val pitchDampingC = 2f * params.suspensionDampingRatio * sqrt(pitchStiffnessNmPerRad * pitchInertia)
            val pitchSpringTorque = pitchStiffnessNmPerRad * (targetSuspPitchDeg - currentPitch) * (PI.toFloat() / 180f)
            val pitchDampingTorque = pitchDampingC * currentPitchRate * (PI.toFloat() / 180f)
            val pitchAccelRadS2 = (pitchSpringTorque - pitchDampingTorque) / pitchInertia
            newPitchRate += pitchAccelRadS2 * (180f / PI.toFloat()) * dt
            newPitch += newPitchRate * dt

            val rollInertia = max(1f, totalMass * (params.trackWidthM * 0.3f) * (params.trackWidthM * 0.3f))
            val rollDampingC = 2f * params.suspensionDampingRatio * sqrt(rollStiffnessNmPerRad * rollInertia)
            val rollSpringTorque = rollStiffnessNmPerRad * (targetSuspRollDeg - currentRoll) * (PI.toFloat() / 180f)
            val rollDampingTorque = rollDampingC * currentRollRate * (PI.toFloat() / 180f)
            val rollAccelRadS2 = (rollSpringTorque - rollDampingTorque) / rollInertia
            newRollRate += rollAccelRadS2 * (180f / PI.toFloat()) * dt
            newRoll += newRollRate * dt
        } else {
             if (abs(currentPitch) < 0.001f && abs(targetSuspPitchDeg) > 0.001f) newPitch = targetSuspPitchDeg
             if (abs(currentRoll) < 0.001f && abs(targetSuspRollDeg) > 0.001f) newRoll = targetSuspRollDeg
        }
        
        return SuspensionState(newPitch, newPitchRate, newRoll, newRollRate)
    }
    
    private data class SuspensionState(val pitch: Float, val pitchRate: Float, val roll: Float, val rollRate: Float)

    fun runSuspensionModel(
        dt: Float,
        prevState: VehicleDynamicState,
        accelKinematic: SensorData.Accelerometer,
        gravitySensorVal: SensorData.Accelerometer,
        speedMs: Float,
        params: CarParameters
    ): VehicleDynamicState {
        val next = calculateSuspensionStep(
            dt = dt,
            currentPitch = prevState.suspensionPitchDeg,
            currentPitchRate = prevState.suspensionPitchRateDegS,
            currentRoll = prevState.suspensionRollDeg,
            currentRollRate = prevState.suspensionRollRateDegS,
            carLongAccel = accelKinematic.y,
            carLatAccel = accelKinematic.x,
            speedMs = speedMs,
            gravityY = gravitySensorVal.y,
            params = params
        )
        return prevState.copy(
            suspensionPitchDeg = next.pitch,
            suspensionRollDeg = next.roll,
            suspensionPitchRateDegS = next.pitchRate,
            suspensionRollRateDegS = next.rollRate
        )
    }

    fun calculateDynamics(
        dt: Float,
        accelKinematic: SensorData.Accelerometer,
        gravitySensorVal: SensorData.Accelerometer,
        speedMs: Float,
        params: CarParameters,
        isParkingBrakeEnabled: Boolean = false,
        yawDeg: Float,
        pitchDeg: Float,
        rollDeg: Float,
        currentBatteryChargePercent: Float,
        isBatteryInRecoveryMode: Boolean,
        weatherMode: WeatherMode = WeatherMode.DRY
    ): VehicleDynamicState {

        val totalMass = params.massKg + params.driverWeightKg
        val carLongAccel = accelKinematic.y
        val carLatAccel = accelKinematic.x
        val carNormalAccel = accelKinematic.z
        
        // --- 1. Suspension Dynamics ---
        val suspState = calculateSuspensionStep(
            dt = dt,
            currentPitch = currentSuspPitchDeg,
            currentPitchRate = currentSuspPitchRateDegS,
            currentRoll = currentSuspRollDeg,
            currentRollRate = currentSuspRollRateDegS,
            carLongAccel = carLongAccel,
            carLatAccel = carLatAccel,
            speedMs = speedMs,
            gravityY = gravitySensorVal.y,
            params = params
        )
        
        currentSuspPitchDeg = suspState.pitch
        currentSuspPitchRateDegS = suspState.pitchRate
        currentSuspRollDeg = suspState.roll
        currentSuspRollRateDegS = suspState.rollRate
        
        // --- 2. Road Orientation Depuration ---
        val totalCorrectionPitch = (params.pitchAccelCorrectionFactor * carLongAccel) + params.pitchOffsetDeg + currentSuspPitchDeg
        val totalCorrectionRoll = (params.rollAccelCorrectionFactor * carLatAccel) + params.rollOffsetDeg + currentSuspRollDeg
        
        val roadPitchDeg = pitchDeg - totalCorrectionPitch
        val roadRollDeg = rollDeg - totalCorrectionRoll
        
        // --- 3. Physics Simulation ---
        val radPitch = roadPitchDeg * (PI.toFloat() / 180f)
        val radRoll = roadRollDeg * (PI.toFloat() / 180f)
        val g = 9.81f
        
        val gravityForceX = totalMass * g * sin(radRoll)
        val gravityForceY = -totalMass * g * sin(radPitch)
        val gravityForceZ = -totalMass * g * cos(radPitch) * cos(radRoll)

        val rho = 1.225f
        val aeroForce = 0.5f * rho * params.dragCoefficient * params.frontalAreaM2 * (speedMs * speedMs)
        val aeroForceVecY = -aeroForce

        val netXForce = totalMass * carLatAccel
        val netYForce = totalMass * carLongAccel
        
        val frictionXForce = netXForce - gravityForceX
        val frictionYForce = netYForce - gravityForceY - aeroForceVecY

        val weightZ = abs(gravityForceZ)
        
        // Calculate Total Normal Force (including inertial effects from Z-axis acceleration)
        // Assumption: Z-axis is Down (SAE J670), so Upward Acceleration is Negative.
        // Impact (Upward) -> Negative Accel -> Term becomes Positive -> Load Increases.
        // Concordant with Right-Hand Rule: X-Forward, Y-Right => Z-Down.
        val dynamicLoadZ = -totalMass * carNormalAccel
        val effectiveWeightZ = (weightZ + dynamicLoadZ).coerceAtLeast(100f)

        // Load Transfer
        val approxGradeForce = -totalMass * gravitySensorVal.y 
        val rollingResEstimate = params.rollingResistanceCoeff * totalMass * 9.81f
        val powertrainForceEstimate = totalMass * carLongAccel + approxGradeForce + aeroForce + rollingResEstimate
        val powertrainReactionMoment = powertrainForceEstimate * params.wheelRadiusM
        val inertialPitchMomentLoad = totalMass * carLongAccel * params.cgHeightM
        val gravityPitchMoment = -gravityForceY * params.cgHeightM 
        
        val totalPitchMomentForLoadTransfer = inertialPitchMomentLoad + powertrainReactionMoment + gravityPitchMoment
        
        val deltaLong = totalPitchMomentForLoadTransfer / params.wheelbaseM
        val deltaLat = (totalMass * carLatAccel * params.cgHeightM) / params.trackWidthM

        val staticFront = effectiveWeightZ * params.weightDistributionFront
        val staticRear = effectiveWeightZ * (1.0f - params.weightDistributionFront)
        
        val fzFl = ((staticFront / 2) - (deltaLong / 2) + (deltaLat / 2)).coerceAtLeast(0f)
        val fzFr = ((staticFront / 2) - (deltaLong / 2) - (deltaLat / 2)).coerceAtLeast(0f)
        val fzRl = ((staticRear / 2) + (deltaLong / 2) + (deltaLat / 2)).coerceAtLeast(0f)
        val fzRr = ((staticRear / 2) + (deltaLong / 2) - (deltaLat / 2)).coerceAtLeast(0f)
        
        val effectiveFrictionCoeff = when(weatherMode) {
            WeatherMode.DRY -> params.tireFrictionCoeff
            WeatherMode.RAIN -> params.tireFrictionCoeff * 0.7f
            WeatherMode.ICE -> params.tireFrictionCoeff * 0.3f
        }
        
        val speedFactor = 1 + (params.rollingResistanceSpeedFactor * abs(speedMs) / 10)
        val rrFl = params.rollingResistanceCoeff * fzFl * speedFactor
        val rrFr = params.rollingResistanceCoeff * fzFr * speedFactor
        val rrRl = params.rollingResistanceCoeff * fzRl * speedFactor
        val rrRr = params.rollingResistanceCoeff * fzRr * speedFactor
        val totalRollingResistance = rrFl + rrFr + rrRl + rrRr

        val powertrainDemand = frictionYForce + totalRollingResistance

        val gearEstimate = estimateGear(speedMs * 3.6f)
        val currentGear = gearEstimate.first
        val currentGearRatio = gearEstimate.second

        var fxFl = -rrFl
        var fxFr = -rrFr
        var fxRl = -rrRl
        var fxRr = -rrRr

        var isRegenActive = false
        var batteryPowerKw = 0f
        var isBatteryAssisting = false
        var isBatteryRegenerating = false
        var isEngineCharging = false
        
        // Define common variables for both branches
        val wheelAngularVelocity = if (params.wheelRadiusM > 0) abs(speedMs) / params.wheelRadiusM else 0f
        val wheelRPM = (wheelAngularVelocity * 60) / (2 * PI.toFloat())
        
        val isParked = isParkingBrakeEnabled && abs(speedMs) < 0.1f

        if (isParked) {
             fxFl += powertrainDemand / 4
             fxFr += powertrainDemand / 4
             fxRl += powertrainDemand / 4
             fxRr += powertrainDemand / 4
        } else if (powertrainDemand >= 0) {
            fxFl += powertrainDemand / 2
            fxFr += powertrainDemand / 2

            val engineRPM = max(800f, wheelRPM * currentGearRatio)
            val engineOmega = engineRPM * 2 * PI.toFloat() / 60f

            val maxEngineTorqueNm = if (params.hasInternalCombustionEngine) params.maxTorqueNm else 0f

            val canAssist = if (!params.hasInternalCombustionEngine) {
                params.hasElectricMotor && currentBatteryChargePercent > 0.5f
            } else {
                params.hasElectricMotor && !isBatteryInRecoveryMode && currentBatteryChargePercent > params.minBatteryChargeForAssistPercent
            }

            if (canAssist && abs(speedMs) > 2.0f) {
                val maxBatteryPowerWatts = params.maxBatteryPowerHp * 745.7f
                val maxBatteryTorqueNm = params.maxBatteryTorqueNm
                val torqueLimitedByPower = if (engineOmega > 1) maxBatteryPowerWatts / engineOmega else maxBatteryTorqueNm
                val availableAssistTorqueNm = min(maxBatteryTorqueNm, torqueLimitedByPower)
                
                val wheelTorqueDemand = powertrainDemand * params.wheelRadiusM
                val engineTorqueDemand = if (currentGearRatio > 0) wheelTorqueDemand / (currentGearRatio * params.drivetrainEfficiency) else 0f
                
                val evSpeedThreshold = 30f / 3.6f
                val isLowSpeed = abs(speedMs) < evSpeedThreshold
                
                val targetAssistTorque = if (isLowSpeed && availableAssistTorqueNm > engineTorqueDemand) {
                    engineTorqueDemand
                } else {
                    min(availableAssistTorqueNm, engineTorqueDemand * 0.4f)
                }

                if (targetAssistTorque > 1f) {
                    isBatteryAssisting = true
                    batteryPowerKw = (targetAssistTorque * engineOmega) / 1000f
                }
            } else if (params.hasInternalCombustionEngine && params.hasElectricMotor && currentBatteryChargePercent < 98f && abs(speedMs) > 5.0f) {
                val wheelTorqueDemand = powertrainDemand * params.wheelRadiusM
                val engineTorqueDemand = if (currentGearRatio > 0) wheelTorqueDemand / (currentGearRatio * params.drivetrainEfficiency) else 0f
                
                val chargingPowerWatts = params.engineChargingPowerHp * 745.7f
                val chargingTorqueNm = if (engineOmega > 1) chargingPowerWatts / engineOmega else 0f

                if (engineTorqueDemand + chargingTorqueNm < maxEngineTorqueNm) {
                    isEngineCharging = true
                    batteryPowerKw = -chargingPowerWatts / 1000f
                }
            }
        } else {
            val totalBrakingForce = powertrainDemand
            val totalBrakingMag = abs(totalBrakingForce)
            val canRegen = params.hasElectricMotor && abs(speedMs) > 0.5f && !isParkingBrakeEnabled

            val isReverse = (speedMs <= 0.1f && powertrainDemand < -100f)
            
            if (isReverse) {
                 fxFl += powertrainDemand / 2
                 fxFr += powertrainDemand / 2
            } else {
                val maxRegenForceAvailable = if (params.maxRegenTorqueNm > 0 && canRegen) {
                     (params.maxRegenTorqueNm * currentGearRatio) / params.wheelRadiusM
                } else 0f
                
                val engineDragTorque = if (params.hasInternalCombustionEngine) params.maxTorqueNm * 0.15f else 0f
                val maxEngineBrakingForce = if (currentGearRatio > 0) (engineDragTorque * currentGearRatio) / params.wheelRadiusM else 0f

                val regenForceMag = min(totalBrakingMag, maxRegenForceAvailable)
                val remainingAfterRegen = totalBrakingMag - regenForceMag
                
                val engineBrakingMag = min(remainingAfterRegen, maxEngineBrakingForce)
                val frictionBrakingMag = remainingAfterRegen - engineBrakingMag
                
                isRegenActive = regenForceMag > 10f

                if (isRegenActive && currentBatteryChargePercent < 98f) {
                    isBatteryRegenerating = true
                    batteryPowerKw = -(regenForceMag * abs(speedMs)) / 1000f
                }

                val frictionFront = frictionBrakingMag * params.brakeBiasFront
                val frictionRear = frictionBrakingMag * (1.0f - params.brakeBiasFront)
                
                val totalFrontBraking = regenForceMag + engineBrakingMag + frictionFront
                val totalRearBraking = frictionRear
                
                fxFl += -(totalFrontBraking / 2)
                fxFr += -(totalFrontBraking / 2)
                fxRl += -(totalRearBraking / 2)
                fxRr += -(totalRearBraking / 2)
            }
        }

        val totalFz = fzFl + fzFr + fzRl + fzRr
        val safeTotalFz = if (totalFz > 0) totalFz else 1f
        val fyFl = frictionXForce * (fzFl / safeTotalFz)
        val fyFr = frictionXForce * (fzFr / safeTotalFz)
        val fyRl = frictionXForce * (fzRl / safeTotalFz)
        val fyRr = frictionXForce * (fzRr / safeTotalFz)

        // --- Calculate Limit Polygon (G-G Diagram) based on First Wheel Slip ---
        val vAbs = abs(speedMs)
        val isMinChargeOk = if (!params.hasInternalCombustionEngine) currentBatteryChargePercent > 0.5f else (!isBatteryInRecoveryMode && currentBatteryChargePercent > params.minBatteryChargeForAssistPercent)
        val batteryPowerAvailable = if (params.hasElectricMotor && isMinChargeOk) params.maxBatteryPowerHp * 745.7f else 0f
        val pLimitWatts = (if (params.hasInternalCombustionEngine) params.maxPowerHp * 745.7f else 0f) + batteryPowerAvailable
        val forceLimitPower = if (vAbs > 1.0f) pLimitWatts / vAbs else pLimitWatts
        val batteryTorqueAvailable = if (params.hasElectricMotor && isMinChargeOk) params.maxBatteryTorqueNm else 0f
        val totalMaxTorqueNm = (if (params.hasInternalCombustionEngine) params.maxTorqueNm else 0f) + batteryTorqueAvailable
        val forceLimitTorque = (totalMaxTorqueNm * currentGearRatio) / params.wheelRadiusM
        val engineForceLimit = min(forceLimitPower, forceLimitTorque)
        
        val maxEngineAccelG = engineForceLimit / (totalMass * 9.81f)
        val dragG = (aeroForce + totalRollingResistance) / (totalMass * 9.81f)

        val limitPolygon = ArrayList<AccelPoint>()
        val numPoints = 36
        
        val kLong = (totalMass * params.cgHeightM) / params.wheelbaseM
        val kLat = (totalMass * params.cgHeightM) / params.trackWidthM
        
        for (i in 0 until numPoints) {
            val angle = (i * 360f / numPoints) * (PI.toFloat() / 180f)
            val sinA = sin(angle)
            val cosA = cos(angle)
            
            var low = 0f
            var high = 2.0f 
            var limitG = 0f
            
            for (step in 0..8) {
                val gVal = (low + high) / 2
                val ax = gVal * cosA 
                val ay = gVal * sinA 
                
                val dLong = kLong * ay * 9.81f
                val dLat = kLat * ax * 9.81f
                
                val fzF = (effectiveWeightZ * params.weightDistributionFront / 2) - (dLong / 2)
                val fzR = (effectiveWeightZ * (1 - params.weightDistributionFront) / 2) + (dLong / 2)
                
                val fzFL = (fzF + dLat / 2).coerceAtLeast(1f)
                val fzFR = (fzF - dLat / 2).coerceAtLeast(1f)
                val fzRL = (fzR + dLat / 2).coerceAtLeast(1f)
                val fzRR = (fzR - dLat / 2).coerceAtLeast(1f)
                
                var fyFL = 0f; var fyFR = 0f; var fyRL = 0f; var fyRR = 0f
                val totalFy = totalMass * ay * 9.81f 
                
                if (ay > 0) { 
                    fyFL = totalFy / 2
                    fyFR = totalFy / 2
                } else { 
                    fyFL = totalFy * params.brakeBiasFront / 2
                    fyFR = totalFy * params.brakeBiasFront / 2
                    fyRL = totalFy * (1 - params.brakeBiasFront) / 2
                    fyRR = totalFy * (1 - params.brakeBiasFront) / 2
                }
                
                val totalFx = totalMass * ax * 9.81f
                val fxFL = totalFx * (fzFL / effectiveWeightZ)
                val fxFR = totalFx * (fzFR / effectiveWeightZ)
                val fxRL = totalFx * (fzRL / effectiveWeightZ)
                val fxRR = totalFx * (fzRR / effectiveWeightZ)
                
                val mu = effectiveFrictionCoeff
                val slipFL = (fxFL*fxFL + fyFL*fyFL) <= (mu * fzFL)*(mu * fzFL)
                val slipFR = (fxFR*fxFR + fyFR*fyFR) <= (mu * fzFR)*(mu * fzFR)
                val slipRL = (fxRL*fxRL + fyRL*fyRL) <= (mu * fzRL)*(mu * fzRL)
                val slipRR = (fxRR*fxRR + fyRR*fyRR) <= (mu * fzRR)*(mu * fzRR)
                
                if (slipFL && slipFR && slipRL && slipRR) {
                    limitG = gVal
                    low = gVal
                } else {
                    high = gVal
                }
            }
            
            val engineLimitY = maxEngineAccelG - dragG
            
            var finalX = limitG * cosA
            var finalY = limitG * sinA
            
            if (finalY > engineLimitY) {
               if (sinA > 0) {
                   val ratio = engineLimitY / finalY
                   if (ratio < 1) {
                       finalX *= ratio
                       finalY *= ratio
                   }
               }
            }
            
            limitPolygon.add(AccelPoint(finalX, finalY))
        }

        var powerHp = 0f
        var estimatedEngineTorqueNm = 0f
        var electricTorqueNm = 0f
        
        var instantFuelLPerH = 0f
        var instantFuelL100km = 0f
        var instantEnergyKw = 0f
        var instantEnergyKwh100km = 0f

        val showEngineTorque = (powertrainDemand > 0 || (speedMs <= 0.1f && powertrainDemand < -100f)) && !isParked
        
        if (showEngineTorque) {
            val wheelTorqueDemand = abs(powertrainDemand) * params.wheelRadiusM
            val driveEff = params.drivetrainEfficiency.coerceIn(0.1f, 1.0f)
            val engineTorqueDemandTotal = if (currentGearRatio > 0) wheelTorqueDemand / (currentGearRatio * driveEff) else 0f

            val engineRPM = max(800f, wheelRPM * currentGearRatio)
            val engineOmega = engineRPM * (2f * PI.toFloat() / 60f)

            var batteryTorqueEffectNm = 0f
            if (isBatteryAssisting || isEngineCharging) {
                batteryTorqueEffectNm = (batteryPowerKw * 1000f) / engineOmega
            }
            val combustionTorqueDemand = (engineTorqueDemandTotal - batteryTorqueEffectNm).coerceAtLeast(0f)

            if (params.hasInternalCombustionEngine) {
                val combustionPowerWatts = combustionTorqueDemand * engineOmega
                powerHp = combustionPowerWatts / 745.7f
                estimatedEngineTorqueNm = combustionTorqueDemand
                
                var totalIceLoadW = combustionPowerWatts
                if (combustionPowerWatts > 100f || isEngineCharging) totalIceLoadW += params.accessoriesLoadWatts
                
                val fuelPowerInputW = totalIceLoadW / params.engineThermalEfficiency
                
                instantFuelLPerH = (fuelPowerInputW * 3600f) / (params.fuelCalorificValueMJperL * 1_000_000f)
                
                if (abs(speedMs) > 0.5f) {
                    instantFuelL100km = (instantFuelLPerH / (speedMs * 3.6f)) * 100f
                }
                
                instantEnergyKw = batteryPowerKw
            } else {
                instantEnergyKw = batteryPowerKw + (params.accessoriesLoadWatts / 1000f)
            }
            electricTorqueNm = batteryTorqueEffectNm
        } else {
             if (isBatteryRegenerating) {
                 val engineRPM = max(800f, wheelRPM * currentGearRatio)
                 val engineOmega = engineRPM * 2 * PI.toFloat() / 60f
                 val powerWatts = abs(batteryPowerKw) * 1000f
                 electricTorqueNm = if (engineOmega > 1f) powerWatts / engineOmega else 0f
                 instantEnergyKw = batteryPowerKw + (params.accessoriesLoadWatts / 1000f)
             } else {
                 instantEnergyKw = (params.accessoriesLoadWatts / 1000f)
                 if (params.hasInternalCombustionEngine && !params.hasElectricMotor && !isParked) {
                     val idleLoad = params.accessoriesLoadWatts / params.engineThermalEfficiency
                     instantFuelLPerH = (idleLoad * 3600f) / (params.fuelCalorificValueMJperL * 1_000_000f)
                     instantEnergyKw = 0f
                 }
             }
        }
        
        if (abs(speedMs) > 0.5f) {
             instantEnergyKwh100km = (instantEnergyKw / (speedMs * 3.6f)) * 100f
        }

        val peakApparentAccelG = (limitPolygon.maxOfOrNull { it.y } ?: 0f).coerceAtLeast(0f)
        val gravityAccelG = gravityForceY / (totalMass * 9.81f)
        val peakAccelG = peakApparentAccelG + gravityAccelG
        val currentLongAccelG = carLongAccel / 9.81f
        val availableAccelMs2 = (peakAccelG - currentLongAccelG).coerceAtLeast(0f) * 9.81f
        val overtakeTime = if (availableAccelMs2 > 0.1f) sqrt(2 * 25f / availableAccelMs2) else 0f

        val wheelStates = listOf(
            createWheelState("FL", fzFl, fxFl, fyFl, effectiveFrictionCoeff, isRegenActive),
            createWheelState("FR", fzFr, fxFr, fyFr, effectiveFrictionCoeff, isRegenActive),
            createWheelState("RL", fzRl, fxRl, fyRl, effectiveFrictionCoeff, false),
            createWheelState("RR", fzRr, fxRr, fyRr, effectiveFrictionCoeff, false)
        )

        return VehicleDynamicState(
            speedMs = speedMs, 
            currentGear = currentGear, 
            aeroForce = aeroForce, 
            rollingResForce = totalRollingResistance, 
            totalLongitudinalForce = powertrainDemand, 
            wheels = wheelStates,
            carLongAccel = carLongAccel, 
            carLatAccel = carLatAccel, 
            carNormalAccel = carNormalAccel,
            powerHp = powerHp, 
            torqueNm = estimatedEngineTorqueNm, 
            electricTorqueNm = electricTorqueNm,
            wheelAngularVelocityRads = wheelAngularVelocity, 
            maxAchievableAccelG = peakAccelG,
            limitApparentAccelPolygon = limitPolygon,
            overtakeTimeSeconds = overtakeTime,
            frictionForceLong = frictionYForce, 
            frictionForceLat = frictionXForce, 
            gravityForceLong = gravityForceY, 
            gravityForceLat = gravityForceX, 
            aeroForceLong = aeroForceVecY,
            pitchDeg = roadPitchDeg, 
            rollDeg = roadRollDeg, 
            headingDeg = yawDeg,
            suspensionPitchDeg = currentSuspPitchDeg,
            suspensionRollDeg = currentSuspRollDeg,
            suspensionPitchRateDegS = currentSuspPitchRateDegS,
            suspensionRollRateDegS = currentSuspRollRateDegS,
            instantFuelConsumptionLitersPerHour = instantFuelLPerH,
            instantFuelConsumptionL100km = instantFuelL100km,
            instantEnergyConsumptionKwh100km = instantEnergyKwh100km,
            instantFuelRateLitersPerHour = instantFuelLPerH,
            instantEnergyRateKw = instantEnergyKw,
            batteryPowerKw = batteryPowerKw,
            isBatteryAssisting = isBatteryAssisting,
            isBatteryRegenerating = isBatteryRegenerating,
            isEngineCharging = isEngineCharging
        )
    }

    private fun createWheelState(id: String, fz: Float, fx: Float, fy: Float, mu: Float, isRegen: Boolean = false): WheelState {
        val totalPlanarForce = sqrt(fx * fx + fy * fy)
        val limit = mu * fz
        val ratio = if (limit > 0) totalPlanarForce / limit else 0f
        return WheelState(id, fz, fx, fy, limit, ratio, isRegen)
    }

    private fun estimateGear(speedKmh: Float): Pair<Int, Float> {
        return when {
            speedKmh < 10f -> Pair(1, 14.0f)
            speedKmh < 35f -> Pair(1, 14.0f)
            speedKmh < 60f -> Pair(2, 8.5f)
            speedKmh < 90f -> Pair(3, 5.8f)
            speedKmh < 120f -> Pair(4, 4.2f)
            speedKmh < 150f -> Pair(5, 3.2f)
            else -> Pair(6, 2.5f)
        }
    }
}
