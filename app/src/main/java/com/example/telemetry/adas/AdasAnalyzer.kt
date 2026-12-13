/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.adas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import android.util.SizeF
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetectorResult
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max

data class AdasObject(
    val id: Int?,
    val boundingBox: RectF,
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
        history.add(Pair(timestamp, measuredDist))

        while (history.isNotEmpty() && (timestamp - history.first().first) > WINDOW_SIZE_MS) {
            history.removeFirst()
        }

        if (filteredDistance < 0) {
            filteredDistance = measuredDist
        } else {
            filteredDistance = filteredDistance + alphaDist * (measuredDist - filteredDistance)
        }

        // Least-squares slope of distance vs time -> closing speed.
        if (history.size >= 3) {
            val n = history.size.toFloat()
            var sumT = 0.0
            var sumD = 0.0
            var sumTD = 0.0
            var sumT2 = 0.0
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
                val rawSpeedMs = -slope.toFloat()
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

/**
 * Greedy IoU multi-object tracker.
 *
 * MediaPipe's ObjectDetector is a plain detector and provides no persistent tracking ids, so identity
 * has to be reconstructed frame-to-frame to keep the relative-speed / TTC estimate.
 */
private class IouTracker {
    private data class Track(var id: Int, var box: RectF, var lastSeen: Long)

    private val tracks = mutableListOf<Track>()
    private var nextId = 1

    fun update(boxes: List<RectF>, timestamp: Long): IntArray {
        val ids = IntArray(boxes.size) { -1 }
        val used = BooleanArray(tracks.size)

        for (i in boxes.indices) {
            var bestIndex = -1
            var bestIou = IOU_THRESHOLD
            for (j in tracks.indices) {
                if (used[j]) continue
                val iou = iou(boxes[i], tracks[j].box)
                if (iou > bestIou) {
                    bestIou = iou
                    bestIndex = j
                }
            }
            if (bestIndex >= 0) {
                used[bestIndex] = true
                tracks[bestIndex].box = boxes[i]
                tracks[bestIndex].lastSeen = timestamp
                ids[i] = tracks[bestIndex].id
            } else {
                val track = Track(nextId++, boxes[i], timestamp)
                tracks.add(track)
                ids[i] = track.id
            }
        }

        tracks.removeAll { timestamp - it.lastSeen > MAX_AGE_MS }
        return ids
    }

    private fun iou(a: RectF, b: RectF): Float {
        val interX = max(0f, minOf(a.right, b.right) - maxOf(a.left, b.left))
        val interY = max(0f, minOf(a.bottom, b.bottom) - maxOf(a.top, b.top))
        val inter = interX * interY
        val union = a.width() * a.height() + b.width() * b.height() - inter
        return if (union > 0f) inter / union else 0f
    }

    private companion object {
        const val IOU_THRESHOLD = 0.3f
        const val MAX_AGE_MS = 1000L
    }
}

/**
 * On-device ADAS analyzer backed by MediaPipe Tasks Vision ObjectDetector with the COCO
 * EfficientDet-Lite2 model (448x448, 80 COCO classes, Apache-2.0).
 *
 * IMPORTANT: this runs the detector in [RunningMode.IMAGE] (synchronous `detect`) rather than
 * `RunningMode.LIVE_STREAM` (`detectAsync`). The LIVE_STREAM result-callback path aborts the process
 * on Android (JNI `GetObjectClass` on a null object from MediaPipe's `OutputHandler`; upstream
 * google-ai-edge/mediapipe#6085 "detect_async causes silent process exit in live stream mode").
 * IMAGE mode is stateless and has no native callback thread; frame pacing is handled by CameraX's
 * STRATEGY_KEEP_ONLY_LATEST plus a single-thread executor.
 */
class AdasAnalyzer(
    context: Context,
    @Volatile var maxWorkloadDistance: Float,
    @Volatile var audioEnabled: Boolean,
    scoreThreshold: Float = 0.3f,
    maxResults: Int = 15,
    private val onResults: (AdasFrame) -> Unit
) : ImageAnalysis.Analyzer {

    private companion object {
        const val TAG = "AdasAnalyzer"
        const val MODEL_ASSET = "efficientdet_lite2.tflite"
        const val DEFAULT_FOCAL_LENGTH_MM = 5.0f
        const val DEFAULT_SENSOR_WIDTH_MM = 6.0f
        // CPU is the reliable default; GPU is faster on Snapdragon but is not enabled by default to
        // avoid native-delegate crashes on unknown devices.
        val DELEGATE = Delegate.CPU
    }

    private val detector: ObjectDetector
    private val trackers = ConcurrentHashMap<Int, ObjectTracker>()
    private val iouTracker = IouTracker()

    // Camera Intrinsics
    private var focalLengthMm: Float = 0f
    private var sensorSize: SizeF? = null

    private val toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
    private var lastAlertTime = 0L
    private var lastLogTime = 0L

    init {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(MODEL_ASSET)
            .setDelegate(DELEGATE)
            .build()
        val options = ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setScoreThreshold(scoreThreshold)
            .setMaxResults(maxResults)
            .build()
        detector = ObjectDetector.createFromOptions(context, options)
    }

    fun setCameraIntrinsics(fLength: Float, size: SizeF) {
        focalLengthMm = fLength
        sensorSize = size
    }

    /** Releases the MediaPipe detector and the tone generator. Call when the analyzer is no longer used. */
    fun release() {
        try { detector.close() } catch (_: Exception) {}
        try { toneGenerator.release() } catch (_: Exception) {}
    }

    override fun analyze(imageProxy: ImageProxy) {
        try {
            val rotation = imageProxy.imageInfo.rotationDegrees
            val source = imageProxy.toBitmap()
            val bitmap = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            } else {
                source
            }
            val result = detector.detect(BitmapImageBuilder(bitmap).build())
            handleResult(result, bitmap.width, bitmap.height)
        } catch (e: Exception) {
            Log.e(TAG, "analyze failed", e)
        } finally {
            imageProxy.close()
        }
    }

    private fun handleResult(result: ObjectDetectorResult, width: Int, height: Int) {
        val timestamp = System.currentTimeMillis()

        // Focal length in pixels: (f_mm / sensor_width_mm) * image_width_px. analyze() already rotated
        // the bitmap, so the image width maps to the physical sensor width.
        val fMm = if (focalLengthMm > 0) focalLengthMm else DEFAULT_FOCAL_LENGTH_MM
        val sWidthMm = if (sensorSize != null) sensorSize!!.width else DEFAULT_SENSOR_WIDTH_MM
        val fPixels = if (sWidthMm > 0f) (fMm / sWidthMm) * width else width.toFloat()

        val detections = result.detections()

        val boxes = ArrayList<RectF>(detections.size)
        val types = ArrayList<String>(detections.size)
        val realWidths = ArrayList<Float>(detections.size)
        val confidences = ArrayList<Float>(detections.size)

        for (det in detections) {
            val category = det.categories().firstOrNull() ?: continue
            val classInfo = cocoClass(category.categoryName())
            boxes.add(det.boundingBox())
            realWidths.add(classInfo.first)
            types.add(classInfo.second)
            confidences.add(category.score())
        }

        val ids = iouTracker.update(boxes, timestamp)
        val currentIds = HashSet<Int>()

        val adasObjects = ArrayList<AdasObject>(boxes.size)
        for (i in boxes.indices) {
            val box = boxes[i]
            val realWidth = realWidths[i]
            val type = types[i]
            val confidence = confidences[i]

            val objectWidthPx = box.width().coerceAtLeast(1f)
            val rawDistance = (realWidth * fPixels) / objectWidthPx
            if (rawDistance > maxWorkloadDistance) continue

            val id = ids[i]
            currentIds.add(id)

            var distance = rawDistance
            var speedKmh = 0f
            val tracker = trackers.getOrPut(id) { ObjectTracker(id) }
            val (smoothDist, smoothSpeedMs) = tracker.update(rawDistance, timestamp)
            if (tracker.framesTracked > 5) {
                distance = smoothDist
                speedKmh = smoothSpeedMs * 3.6f
            }

            // Danger logic applies only to traffic participants.
            val isTraffic = type != "Object"
            val isStationary = abs(speedKmh) < 3.0f
            val closingSpeedMs = max(0f, speedKmh / 3.6f)
            val requiredSafeDist = if (isTraffic && closingSpeedMs > 1.0f) {
                val reactionDist = closingSpeedMs * 1.5f
                val brakingDist = (closingSpeedMs * closingSpeedMs) / (2 * 6f) // 0.6g braking
                reactionDist + brakingDist
            } else {
                0f
            }
            val isCollision = (isTraffic && !isStationary && distance < requiredSafeDist)
            val isPanic = isTraffic && distance < 1.5f
            val isTailgating = (type == "Car" || type == "Bus" || type == "Truck") && isStationary && distance < 3.0f
            val isDangerous = isPanic || isCollision || isTailgating
            val ttc = if (speedKmh > 1f) distance / (speedKmh / 3.6f) else Float.POSITIVE_INFINITY

            adasObjects.add(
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
            )
        }

        // Cleanup stale trackers
        trackers.keys.removeIf { !currentIds.contains(it) && (timestamp - (trackers[it]?.lastTimestamp ?: 0)) > 2000 }

        // Audio alert
        if (adasObjects.any { it.isDangerous } && audioEnabled) {
            val minDist = adasObjects.filter { it.isDangerous }.minOfOrNull { it.distanceMeters } ?: 10f
            val (toneType, duration, interval) = when {
                minDist < 1.5f -> Triple(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 150, 200) // Panic
                else -> Triple(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 100, 600) // Warning
            }
            if (timestamp - lastAlertTime > interval) {
                try { toneGenerator.startTone(toneType, duration) } catch (_: Exception) {}
                lastAlertTime = timestamp
            }
        }

        // Throttled diagnostic: raw COCO classes + final ADAS object count + frame size.
        if (detections.isNotEmpty() && timestamp - lastLogTime > 1000L) {
            lastLogTime = timestamp
            val rawStr = detections.joinToString { d ->
                val c = d.categories().firstOrNull()
                "${c?.categoryName()}=${"%.2f".format(c?.score() ?: 0f)}"
            }
            Log.d(TAG, "frame=${width}x$height raw=[$rawStr] objects=${adasObjects.size}")
        }

        onResults(AdasFrame(adasObjects, width, height, 0, timestamp))
    }

    /**
     * Maps a COCO label to (real-world object width in meters, coarse ADAS class).
     * Traffic participants get a specific class and a realistic width; any other COCO object is kept
     * as "Object" so the detector output is visible rather than silently dropped.
     */
    private fun cocoClass(label: String): Pair<Float, String> = when (label.lowercase()) {
        "person" -> 0.5f to "Person"
        "bicycle" -> 0.6f to "Bicycle"
        "motorcycle" -> 0.8f to "Motorcycle"
        "car" -> 1.8f to "Car"
        "bus" -> 2.5f to "Bus"
        "truck" -> 2.5f to "Truck"
        "train" -> 3.0f to "Train"
        "traffic light" -> 0.3f to "Sign"
        "stop sign" -> 0.7f to "Sign"
        "fire hydrant" -> 0.3f to "Sign"
        "parking meter" -> 0.3f to "Sign"
        "bench" -> 1.5f to "Object"
        else -> 1.0f to "Object"
    }
}
