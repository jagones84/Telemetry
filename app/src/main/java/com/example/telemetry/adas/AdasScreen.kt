/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.adas

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import com.example.telemetry.data.CarParameters
import java.util.concurrent.Executors
import kotlin.math.abs

@Composable
fun AdasScreen(carParameters: CarParameters) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasCameraPermission = granted
        }
    )

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    if (hasCameraPermission) {
        CameraContent(carParameters)
    } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Camera permission is required for ADAS features", color = Color.White)
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                    Text("Grant Permission")
                }
            }
        }
    }
}

@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun CameraContent(carParameters: CarParameters) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var adasFrame by remember { mutableStateOf<AdasFrame?>(null) }

    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val previewView = remember { PreviewView(context).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }}

    // Single shared analyzer + executor for the whole composable lifetime so that editing ADAS
    // parameters no longer leaks a thread pool, the detector or the tone generator.
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    // The analyzer runs on a background executor, so the Compose state must be updated on the main
    // thread for the overlay to actually recompose.
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val adasAnalyzer = remember {
        AdasAnalyzer(
            context = context.applicationContext,
            maxWorkloadDistance = carParameters.adasMaxWorkloadDistance,
            audioEnabled = carParameters.adasAudioEnabled
        ) { frame ->
            mainHandler.post { adasFrame = frame }
        }
    }

    // Keep detection parameters in sync without rebinding the camera.
    LaunchedEffect(carParameters) {
        adasAnalyzer.maxWorkloadDistance = carParameters.adasMaxWorkloadDistance
        adasAnalyzer.audioEnabled = carParameters.adasAudioEnabled
    }

    DisposableEffect(Unit) {
        onDispose {
            adasAnalyzer.release()
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(lifecycleOwner) {
        val cameraProvider = cameraProviderFuture.get()
        val preview = Preview.Builder().build()
        val selector = CameraSelector.DEFAULT_BACK_CAMERA

        val analyzer = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .build()

        analyzer.setAnalyzer(analysisExecutor, adasAnalyzer)

        try {
            cameraProvider.unbindAll()
            val camera = cameraProvider.bindToLifecycle(
                lifecycleOwner,
                selector,
                preview,
                analyzer
            )

            // Query Intrinsics
            val camera2Info = Camera2CameraInfo.from(camera.cameraInfo)
            val focalLengths = camera2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val sensorSize = camera2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)

            if (focalLengths != null && focalLengths.isNotEmpty() && sensorSize != null) {
                adasAnalyzer.setCameraIntrinsics(focalLengths[0], sensorSize)
            }

            preview.setSurfaceProvider(previewView.surfaceProvider)
        } catch (e: Exception) {
            Log.e("AdasScreen", "Use case binding failed", e)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Overlay
        val textPaint = remember {
            android.graphics.Paint().apply {
                color = android.graphics.Color.WHITE
                textSize = 40f
                isAntiAlias = true
                setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
            }
        }
        
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frame = adasFrame ?: return@Canvas
            
            val canvasWidth = size.width
            val canvasHeight = size.height
            
            // Adjust for FILL_CENTER cropping
            val scale = maxOf(canvasWidth / frame.sourceWidth, canvasHeight / frame.sourceHeight)
            val scaledWidth = frame.sourceWidth * scale
            val scaledHeight = frame.sourceHeight * scale
            val offsetX = (canvasWidth - scaledWidth) / 2
            val offsetY = (canvasHeight - scaledHeight) / 2

            frame.objects.forEach { obj ->
                val box = obj.boundingBox
                val left = box.left * scale + offsetX
                val top = box.top * scale + offsetY
                val right = box.right * scale + offsetX
                val bottom = box.bottom * scale + offsetY
                
                val color = when {
                    obj.isDangerous -> Color.Red
                    obj.objectType == "Object" -> Color.Yellow
                    obj.timeToCollision < 5.0 -> Color(0xFFFF8800) // Orange
                    else -> Color.Green
                }

                // Draw Box
                drawRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(right - left, bottom - top),
                    style = Stroke(width = 8f)
                )

                // Info Text: "Type distance" then speed / TTC, clamped on-screen.
                val lineH = textPaint.textSize + 8f
                var labelY = if (top > lineH) top - 10f else bottom + lineH
                textPaint.color = if (obj.isDangerous) android.graphics.Color.RED else android.graphics.Color.WHITE

                drawContext.canvas.nativeCanvas.drawText(
                    "${obj.objectType} %.1fm".format(obj.distanceMeters), left, labelY, textPaint
                )
                labelY += lineH
                if (abs(obj.relativeSpeedKmh) > 1) {
                    drawContext.canvas.nativeCanvas.drawText(
                        "%.0f km/h".format(obj.relativeSpeedKmh), left, labelY, textPaint
                    )
                    labelY += lineH
                }
                if (obj.timeToCollision < 100) {
                    drawContext.canvas.nativeCanvas.drawText(
                        "TTC %.1fs".format(obj.timeToCollision), left, labelY, textPaint
                    )
                    labelY += lineH
                }
                if (obj.isDangerous) {
                    drawContext.canvas.nativeCanvas.drawText("WARNING", left, labelY, textPaint)
                }
            }
        }
        
        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
             val objectCount = adasFrame?.objects?.size ?: 0
             Text(
                 text = "ADAS Active (Beta)  •  objects: $objectCount",
                 color = if (objectCount > 0) Color.Yellow else Color.Cyan,
                 modifier = Modifier.align(Alignment.TopEnd).background(Color.Black.copy(alpha=0.5f)).padding(8.dp)
             )
        }
    }
}
