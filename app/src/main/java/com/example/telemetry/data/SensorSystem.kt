/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.data

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

data class CombinedSensorData(
    val accel: SensorData.Accelerometer, // Raw/Total Acceleration (including gravity)
    val gravity: SensorData.Accelerometer, // Gravity component
    val linearAccel: SensorData.Accelerometer, // Linear (Kinematic) Acceleration (excluding gravity)
    val orientation: FloatArray = FloatArray(3), // Legacy: Device-frame orientation
    val rotationVector: FloatArray = FloatArray(5) // Raw Rotation Vector
)

class SensorSystem(private val context: Context) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun getSensorData(): Flow<CombinedSensorData> = callbackFlow {
        val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val linearSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        var lastAccel = SensorData.Accelerometer(0f, 0f, 0f)
        var lastGravity = SensorData.Accelerometer(0f, 0f, 9.81f)
        var lastLinear = SensorData.Accelerometer(0f, 0f, 0f)
        var lastOrientation = FloatArray(3)
        var lastRotationVector = FloatArray(5)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                event?.let {
                    when (it.sensor.type) {
                        Sensor.TYPE_ACCELEROMETER -> {
                            lastAccel = SensorData.Accelerometer(it.values[0], it.values[1], it.values[2])
                            // Fallback Removed: If no Gravity sensor is present, we do NOT estimate it from Accel.
                            // This ensures Pitch/Roll are strictly independent of translational acceleration.
                        }
                        Sensor.TYPE_GRAVITY -> {
                            lastGravity = SensorData.Accelerometer(it.values[0], it.values[1], it.values[2])
                        }
                        Sensor.TYPE_LINEAR_ACCELERATION -> {
                            lastLinear = SensorData.Accelerometer(it.values[0], it.values[1], it.values[2])
                        }
                        Sensor.TYPE_ROTATION_VECTOR -> {
                            lastRotationVector = it.values.clone()
                            val rotationMatrix = FloatArray(9)
                            SensorManager.getRotationMatrixFromVector(rotationMatrix, it.values)
                            val orientationAngles = FloatArray(3)
                            SensorManager.getOrientation(rotationMatrix, orientationAngles)
                            // Convert radians to degrees
                            lastOrientation[0] = Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
                            lastOrientation[1] = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()
                            lastOrientation[2] = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()
                        }
                    }
                    trySend(CombinedSensorData(lastAccel, lastGravity, lastLinear, lastOrientation, lastRotationVector))
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        val handler = Handler(Looper.getMainLooper())
        
        sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_GAME, handler)
        sensorManager.registerListener(listener, gravitySensor, SensorManager.SENSOR_DELAY_GAME, handler)
        sensorManager.registerListener(listener, linearSensor, SensorManager.SENSOR_DELAY_GAME, handler)
        sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_GAME, handler)

        awaitClose {
            sensorManager.unregisterListener(listener)
        }
    }.conflate()

    @SuppressLint("MissingPermission")
    fun getLocationData(): Flow<Location?> = callbackFlow {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location)
            }
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        try {
            var requesting = false
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 
                    100L, 
                    0f, 
                    listener, 
                    Looper.getMainLooper()
                )
                requesting = true
            }
            
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    100L,
                    0f,
                    listener, 
                    Looper.getMainLooper()
                )
                requesting = true
            }

            if (!requesting) {
                 trySend(null)
            }
        } catch (e: Exception) {
            trySend(null)
        }

        awaitClose {
            try {
                locationManager.removeUpdates(listener)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }.conflate()
}
