/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.adas

import android.graphics.Rect
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.SizeF
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class AdasObject(
    val id: Int?, 
    val boundingBox: Rect,
    val distanceMeters: Float,
    val relativeSpeedKmh: Float, // Positive = Closing in (Distance decreasing)
    val objectType: String, 
    val isDangerous: Boolean,
    val timeToCollision: Float, // Seconds
    val confidence: Float
)

data class AdasFrame(
    val objects: List<AdasObject>,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val rotationDegrees: Int,
    val timestamp: Long
)

// Improved 1D Tracker with Linear Regression for Robust Speed Estimation
class ObjectTracker(val id: Int) {
    // Sliding Window for regression (time, distance)
    private val history = ArrayDeque<Pair<Long, Float>>()
    private val WINDOW_SIZE_MS = 600L // 0.6 second window
    
    var filteredDistance: Float = -1f
    var filteredSpeedMs: Float = 0f
    var lastTimestamp: Long = 0L
    var framesTracked = 0
    
    // Low pass filter for distance display (smoothing only)
    private val alphaDist = 0.2f

    fun update(measuredDist: Float, timestamp: Long): Pair<Float, Float> {
        // 1. Update History
        history.add(Pair(timestamp, measuredDist))
        
        // Remove old points
        while (history.isNotEmpty() && (timestamp - history.first().first) > WINDOW_SIZE_MS) {
            history.removeFirst()
        }
        
        // 2. Filter Distance (Exponential Moving Average for Display)
        if (filteredDistance < 0) {
            filteredDistance = measuredDist
        } else {
            filteredDistance = filteredDistance + alphaDist * (measuredDist - filteredDistance)
        }
        
        // 3. Calculate Speed using Linear Regression (Least Squares)
        // Model: Distance = Speed * Time + Intercept
        // Slope = -Speed (since we define +Speed as closing/decreasing distance)
        
        if (history.size >= 3) {
            val n = history.size.toFloat()
            var sumT = 0.0
            var sumD = 0.0
            var sumTD = 0.0
            var sumT2 = 0.0
            
            // Normalize time
            val t0 = history.first().first
            
            for ((t, d) in history) {
                val tn = (t - t0) / 1000.0 // seconds
                sumT += tn
                sumD += d
                sumTD += tn * d
                sumT2 += tn * tn
            }
            
            val denominator = n * sumT2 - sumT * sumT
            if (denominator > 0.0001) {
                val slope = (n * sumTD - sumT * sumD) / denominator
                // Slope is m/s. Negative slope = Distance decreasing.
                val rawSpeedMs = -slope.toFloat()
                
                // 4. Thresholding / clamping
                // If speed is very low (< 3.0 km/h), assume 0 (Stationary) to prevent noise
                filteredSpeedMs = if (abs(rawSpeedMs) < 0.8f) 0f else rawSpeedMs
            }
        } else {
            filteredSpeedMs = 0f
        }

        lastTimestamp = timestamp
        framesTracked++
        
        return Pair(filteredDistance, filteredSpeedMs)
    }
}

class AdasAnalyzer(
    private val warningDistanceThreshold: Float,
    private val warningSpeedThreshold: Float,
    private val maxWorkloadDistance: Float,
    private val audioEnabled: Boolean,
    private val onResults: (AdasFrame) -> Unit
) : ImageAnalysis.Analyzer {

    private val options = ObjectDetectorOptions.Builder()
        .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
        .enableMultipleObjects()
        .enableClassification()
        .build()

    private val detector: ObjectDetector = ObjectDetection.getClient(options)
    
    private val trackers = ConcurrentHashMap<Int, ObjectTracker>()
    
    // Camera Intrinsics
    private var focalLengthMm: Float = 0f
    private var sensorSize: SizeF? = null
    
    private val DEFAULT_FOCAL_LENGTH_MM = 5.0f 
    private val DEFAULT_SENSOR_WIDTH_MM = 6.0f 

    private val toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
    private var lastAlertTime = 0L

    fun setCameraIntrinsics(fLength: Float, size: SizeF) {
        focalLengthMm = fLength
        sensorSize = size
    }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val rotation = imageProxy.imageInfo.rotationDegrees
            val image = InputImage.fromMediaImage(mediaImage, rotation)
            val timestamp = System.currentTimeMillis()
            
            val fMm = if (focalLengthMm > 0) focalLengthMm else DEFAULT_FOCAL_LENGTH_MM
            val sWidthMm = if (sensorSize != null) sensorSize!!.width else DEFAULT_SENSOR_WIDTH_MM
            val sHeightMm = if (sensorSize != null) sensorSize!!.height else (sWidthMm * 0.75f)

            val sensorDimensionForWidth = if (rotation == 0 || rotation == 180) sWidthMm else sHeightMm
            
            val fPixels = if (sensorDimensionForWidth > 0) {
                (fMm / sensorDimensionForWidth) * image.width
            } else {
                image.width.toFloat()
            }

            detector.process(image)
                .addOnSuccessListener { detectedObjects ->
                    val currentIds = mutableSetOf<Int>()
                    
                    val adasObjects = detectedObjects.mapNotNull { obj ->
                        val box = obj.boundingBox
                        val id = obj.trackingId
                        val label = obj.labels.firstOrNull()?.text ?: "Unknown"
                        val confidence = obj.labels.firstOrNull()?.confidence ?: 0f

                        if (label in listOf("Home good", "Fashion good", "Food", "Plant", "Document", "Place")) {
                            return@mapNotNull null
                        }
                        
                        val aspectRatio = if (box.height() > 0) box.width().toFloat() / box.height() else 1.0f
                        
                        val (estimatedRealWidth, type) = when {
                            label == "Person" -> Pair(0.5f, "Person")
                            aspectRatio > 2.5f -> Pair(4.5f, "Bus/Truck")
                            aspectRatio > 1.0f -> Pair(1.8f, "Car")
                            aspectRatio < 0.6f -> Pair(0.5f, "Person")
                            else -> Pair(1.0f, "Object")
                        }

                        val objectWidthPx = box.width().toFloat().coerceAtLeast(1f)
                        val rawDistance = (estimatedRealWidth * fPixels) / objectWidthPx
                        
                        if (rawDistance > maxWorkloadDistance) return@mapNotNull null

                        // Tracking & Smoothing
                        var distance = rawDistance
                        var speedKmh = 0f
                        
                        if (id != null) {
                            currentIds.add(id)
                            val tracker = trackers.getOrPut(id) { ObjectTracker(id) }
                            val (smoothDist, smoothSpeedMs) = tracker.update(rawDistance, timestamp)
                            
                            // Only use smoothed values if tracked for a few frames to settle filter
                            if (tracker.framesTracked > 5) { 
                                distance = smoothDist
                                speedKmh = smoothSpeedMs * 3.6f
                            }
                        }

                        // Danger Logic
                        // Fixed Objects (Speed ~ 0) should be GREEN unless VERY CLOSE (Panic)
                        val isStationary = abs(speedKmh) < 3.0f

                        // 1. Forward Collision Warning (Dynamic)
                        val closingSpeedMs = max(0f, speedKmh / 3.6f)
                        val requiredSafeDist = if (closingSpeedMs > 1.0f) {
                             // Only calculate safe distance if actually closing in
                             val reactionDist = closingSpeedMs * 1.5f
                             val brakingDist = (closingSpeedMs * closingSpeedMs) / (2 * 6f) // 0.6g braking
                             reactionDist + brakingDist
                        } else {
                            0f
                        }
                        
                        // Strict Collision Logic: Must be closing in fast enough AND within calculated safe distance
                        val isCollision = (!isStationary && distance < requiredSafeDist)

                        // 2. Panic / Bumper-to-Bumper
                        // Only warn if SUPER close (< 1.5m) regardless of speed
                        // 1.5m is approx half a car length/motorcycle length.
                        val isPanic = distance < 1.5f 

                        // 3. Tailgating (Stopped traffic)
                        // Only warn if stopped very close (< 3.0m). 
                        // CRITICAL FIX: Only apply tailgating warning to VEHICLES. 
                        // Generic "Objects" (furniture, boxes) should not trigger tailgating logic indoors.
                        val isTailgating = if (type == "Car" || type == "Bus/Truck") {
                             isStationary && distance < 3.0f 
                        } else {
                             false
                        }
                        
                        // Combine
                        val isDangerous = isPanic || isCollision || isTailgating
                        
                        val ttc = if (speedKmh > 1f) distance / (speedKmh / 3.6f) else Float.POSITIVE_INFINITY

                        AdasObject(
                            id = id,
                            boundingBox = box,
                            distanceMeters = distance,
                            relativeSpeedKmh = speedKmh,
                            objectType = type,
                            isDangerous = isDangerous,
                            timeToCollision = ttc,
                            confidence = confidence
                        )
                    }

                    // Cleanup
                    trackers.keys.removeIf { !currentIds.contains(it) && (timestamp - (trackers[it]?.lastTimestamp ?: 0)) > 2000 }

                    // Audio
                    if (adasObjects.any { it.isDangerous } && audioEnabled) {
                        val minDist = adasObjects.filter { it.isDangerous }.minOfOrNull { it.distanceMeters } ?: 10f
                        
                        // Beep Pattern
                        val (toneType, duration, interval) = when {
                            minDist < 1.5f -> Triple(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 150, 200) // Panic
                            else -> Triple(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 100, 600) // Warning
                        }

                        if (timestamp - lastAlertTime > interval) {
                            try {
                                toneGenerator.startTone(toneType, duration)
                            } catch (_: Exception) {}
                            lastAlertTime = timestamp
                        }
                    }

                    onResults(AdasFrame(adasObjects, image.width, image.height, rotation, timestamp))
                    imageProxy.close()
                }
                .addOnFailureListener {
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }
}
