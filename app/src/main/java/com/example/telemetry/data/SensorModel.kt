/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.data

import android.view.Surface
import kotlin.math.PI
import kotlin.math.sqrt

sealed class SensorData {
    data class Accelerometer(val x: Float, val y: Float, val z: Float) : SensorData() {
        fun magnitude() = sqrt(x*x + y*y + z*z)
        operator fun minus(other: Accelerometer) = Accelerometer(x - other.x, y - other.y, z - other.z)
        operator fun plus(other: Accelerometer) = Accelerometer(x + other.x, y + other.y, z + other.z)
        operator fun times(scalar: Float) = Accelerometer(x * scalar, y * scalar, z * scalar)
    }
}

// Moved from TelemetryViewModel to be accessible by Optimizer
data class SuspensionSample(
    val timestampNano: Long,
    val longAccel: Float, // Car Frame Longitudinal Acceleration
    val latAccel: Float,  // Car Frame Lateral Acceleration
    val pitch: Float,
    val roll: Float,
    val speedMs: Float, // Added Speed for Powertrain simulation
    val gravityY: Float // Added Gravity Y for Grade simulation
)

data class TrajectoryPoint(
    val x: Float,
    val y: Float,
    val z: Float,
    val speed: Float,
    val timestamp: Long,
    val latAccel: Float = 0f,
    val longAccel: Float = 0f,
    val lat: Double = 0.0,
    val lon: Double = 0.0
)

data class StopPoint(
    val x: Float,
    val y: Float,
    val startTime: Long,
    val endTime: Long,
    val lat: Double = 0.0,
    val lon: Double = 0.0
)

data class Lap(
    val lapNumber: Int,
    val timeSeconds: Float,
    val maxSpeedKmh: Float,
    val avgSpeedKmh: Float
)

data class TripStats(
    val totalDistanceMeters: Float = 0f,
    val totalFuelConsumedLiters: Float = 0f,
    val totalFuelCostEuros: Float = 0f,
    val totalEnergyConsumedKwh: Float = 0f,
    val totalEnergyCostEuros: Float = 0f,
    val totalMovingTimeSeconds: Float = 0f,
    val maxSpeedMs: Float = 0f,
    val startTimestamp: Long = 0L // 0 means not started or reset
)

enum class WeatherMode {
    DRY, RAIN, ICE
}

enum class PoiType { 
    FUEL, FOOD, BAR, 
    PARKING_FREE, PARKING_PAID, 
    HOTEL, SHOP, BANK, MEDICAL, POLICE, TOURISM, 
    UNKNOWN 
}

data class MapPoi(val id: Long, val lat: Double, val lon: Double, val type: PoiType, val name: String)

enum class IdentificationStep {
    NONE,
    GEOMETRIC_COLLECTING,
    GEOMETRIC_CALCULATING,
    PHYSICAL_COLLECTING,
    PHYSICAL_CALCULATING
}

data class IdentificationStats(
    val lastResultGeometric: String = "",
    val lastResultPhysical: String = "",
    val sampleCount: Int = 0,
    val geometricError: Float = 0f,
    val physicalError: Float = 0f
)

data class TelemetryState(
    // linearAcceleration: Kinematic Acceleration (Sensor Fusion) in Car Frame
    val acceleration: SensorData.Accelerometer = SensorData.Accelerometer(0f, 0f, 0f),
    
    // gravity: Gravity Vector in Car Frame
    val gravity: SensorData.Accelerometer = SensorData.Accelerometer(0f, 0f, 9.81f),
    
    // orientation: Azimuth/Yaw, Pitch, Roll in degrees from sensor
    val orientation: FloatArray = FloatArray(3),
    
    // Offsets for display calibration
    val pitchOffset: Float = 0f,
    val rollOffset: Float = 0f,
    val yawOffset: Float = 0f,

    // Rotation Matrix (3x3 row-major) to align Sensor Frame to Car Frame (determined by Calibration)
    val rotationMatrix: List<Float> = listOf(
        1f, 0f, 0f,
        0f, 1f, 0f,
        0f, 0f, 1f
    ),
    val screenRotation: Int = Surface.ROTATION_0,
    val dynamics: VehicleDynamicState = VehicleDynamicState(),
    val carParameters: CarParameters = CarParameters(),
    val isTestModeEnabled: Boolean = false,
    val manualSpeedKmh: Float = 0f,
    val lastKnownSpeedMs: Float = 0f,
    val filterCutoffHz: Float = 1.0f,
    val jerkMs3: Float = 0f,
    val trajectory: List<TrajectoryPoint> = emptyList(),
    val stops: List<StopPoint> = emptyList(), // Points where car was stationary > 15 mins
    val laps: List<Lap> = emptyList(),
    val currentLapStartTime: Long = 0L,
    
    val tripStats: TripStats = TripStats(),

    // Parking Brake State (True = Red/On, False = Grey/Off)
    val isParkingBrakeEnabled: Boolean = false,
    
    // Battery State
    val batteryChargePercent: Float = 50f,
    // Hysteresis State for Battery Assist
    val isBatteryInRecoveryMode: Boolean = false,
    
    // Weather Mode
    val weatherMode: WeatherMode = WeatherMode.DRY,

    // POIs
    val knownPois: List<MapPoi> = emptyList(),
    val showPois: Boolean = false,
    
    // Identification State
    val identificationStep: IdentificationStep = IdentificationStep.NONE,
    val identificationStats: IdentificationStats = IdentificationStats(),
    
    // Legacy flags
    val isSuspensionCalibrating: Boolean = false,
    val isCalculatingParameters: Boolean = false
)

class LowPassFilter {
    private var lastAccelValue = SensorData.Accelerometer(0f, 0f, 0f)
    private var lastOrientationValue = FloatArray(3)
    private var rc: Float = 0.0f
    private var isAccelInitialized = false
    private var isOrientationInitialized = false

    fun setCutoffFrequency(cutoffHz: Float) {
        if (cutoffHz <= 0f) {
            rc = Float.MAX_VALUE
            return
        }
        rc = (1.0f / (2 * PI * cutoffHz)).toFloat()
    }

    fun apply(input: SensorData.Accelerometer, dt: Float): SensorData.Accelerometer {
        if (!isAccelInitialized) {
            lastAccelValue = input
            isAccelInitialized = true
            return input
        }
        if (dt <= 0) return lastAccelValue
        val alpha = dt / (rc + dt)
        lastAccelValue = SensorData.Accelerometer(
            lastAccelValue.x + alpha * (input.x - lastAccelValue.x),
            lastAccelValue.y + alpha * (input.y - lastAccelValue.y),
            lastAccelValue.z + alpha * (input.z - lastAccelValue.z)
        )
        return lastAccelValue
    }

    fun apply(input: FloatArray, dt: Float): FloatArray {
        if (!isOrientationInitialized) {
            lastOrientationValue = input.clone()
            isOrientationInitialized = true
            return input
        }
        if (dt <= 0) return lastOrientationValue.clone()
        val alpha = dt / (rc + dt)
        
        // Handle Yaw wrap-around for filtering
        var deltaYaw = input[0] - lastOrientationValue[0]
        if (deltaYaw > 180) deltaYaw -= 360
        if (deltaYaw < -180) deltaYaw += 360
        var filteredYaw = lastOrientationValue[0] + alpha * deltaYaw
        if (filteredYaw > 360) filteredYaw -= 360
        if (filteredYaw < 0) filteredYaw += 360
        lastOrientationValue[0] = filteredYaw

        lastOrientationValue[1] = lastOrientationValue[1] + alpha * (input[1] - lastOrientationValue[1])
        lastOrientationValue[2] = lastOrientationValue[2] + alpha * (input[2] - lastOrientationValue[2])
        
        return lastOrientationValue.clone()
    }
}
