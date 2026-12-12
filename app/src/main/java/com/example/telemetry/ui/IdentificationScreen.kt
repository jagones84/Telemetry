/*
Copyright © 2025 Giovanni Mauceri. All Rights Reserved.
*/
package com.example.telemetry.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.telemetry.TelemetryViewModel
import com.example.telemetry.data.IdentificationStep
import com.example.telemetry.data.TelemetryState

@Composable
fun IdentificationScreenContent(
    viewModel: TelemetryViewModel,
    state: TelemetryState
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("System Identification", color = TextPrimary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "Two-stage calibration to separate sensor errors from vehicle dynamics.",
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Common Calibration Button (Required for both steps)
        Button(
            onClick = { viewModel.calibrateSensors() },
            colors = ButtonDefaults.buttonColors(containerColor = WarningColor),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
        ) {
            Text("Calibrate Sensors (Zero Orientation)", color = Color.Black)
        }
        Text(
            "Press before starting EACH step when device is stable.",
            color = TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // --- Step 1: Geometric ---
        IdentificationCard(
            title = "Step 1: Static Calibration (Home)",
            description = "1. Zero orientation (Button above).\n2. Start Identification.\n3. Slide device on the table in all directions (accelerate/decelerate/turn) while keeping it flat.",
            stepNumber = 1,
            isActive = state.identificationStep == IdentificationStep.GEOMETRIC_COLLECTING || state.identificationStep == IdentificationStep.GEOMETRIC_CALCULATING,
            isCompleted = state.carParameters.pitchAccelCorrectionFactor != 0f || state.identificationStats.lastResultGeometric.isNotEmpty(),
            isLocked = false,
            stats = if(state.identificationStats.lastResultGeometric.isNotEmpty()) 
                "Result: ${state.identificationStats.lastResultGeometric}\nRMSE: %.4f°".format(state.identificationStats.geometricError) 
                else null,
            onStart = { viewModel.startGeometricIdentification() },
            onStop = { viewModel.stopGeometricIdentification() },
            buttonText = if (state.identificationStep == IdentificationStep.GEOMETRIC_COLLECTING) "Stop & Identify" else "Start Calibration",
            sampleCount = if (state.identificationStep == IdentificationStep.GEOMETRIC_COLLECTING) state.identificationStats.sampleCount else null
        )

        Spacer(modifier = Modifier.height(16.dp))

        // --- Step 2: Physical ---
        // Unlock if correction factors are non-zero (implies Step 1 done/loaded)
        val step1Done = state.carParameters.pitchAccelCorrectionFactor != 0f || state.carParameters.rollAccelCorrectionFactor != 0f
        
        IdentificationCard(
            title = "Step 2: Dynamic Calibration (In-Car)",
            description = "1. Mount phone in car & Zero orientation (Button above).\n2. Drive on a flat, straight road.\n3. Perform acceleration, braking, AND cornering maneuvers.",
            stepNumber = 2,
            isActive = state.identificationStep == IdentificationStep.PHYSICAL_COLLECTING || state.identificationStep == IdentificationStep.PHYSICAL_CALCULATING,
            isCompleted = state.identificationStats.lastResultPhysical.isNotEmpty(), 
            isLocked = !step1Done,
            stats = if(state.identificationStats.lastResultPhysical.isNotEmpty()) 
                "Result: ${state.identificationStats.lastResultPhysical}\nRMSE: %.4f°".format(state.identificationStats.physicalError) 
                else null,
            onStart = { viewModel.startPhysicalIdentification() },
            onStop = { viewModel.stopPhysicalIdentification() },
            buttonText = if (state.identificationStep == IdentificationStep.PHYSICAL_COLLECTING) "Stop & Identify" else "Start Driving ID",
            sampleCount = if (state.identificationStep == IdentificationStep.PHYSICAL_COLLECTING) state.identificationStats.sampleCount else null
        )
        
        if (state.identificationStep == IdentificationStep.GEOMETRIC_CALCULATING || state.identificationStep == IdentificationStep.PHYSICAL_CALCULATING) {
            Spacer(modifier = Modifier.height(24.dp))
            CircularProgressIndicator(color = AccentColor)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Optimizing Parameters... Please Wait", color = AccentColor)
        }
    }
}

@Composable
fun IdentificationCard(
    title: String,
    description: String,
    stepNumber: Int,
    isActive: Boolean,
    isCompleted: Boolean,
    isLocked: Boolean,
    stats: String?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    buttonText: String,
    sampleCount: Int?,
    extraContent: @Composable (() -> Unit)? = null
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) PanelColor.copy(alpha=0.8f) else PanelColor.copy(alpha=0.4f)
        ),
        modifier = Modifier.fillMaxWidth().then(
            if (isActive) Modifier.border(2.dp, AccentColor, RoundedCornerShape(12.dp)) else Modifier
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(if (isLocked) Color.Gray else if (isCompleted) SuccessColor else AccentColor, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCompleted) {
                        Icon(Icons.Default.CheckCircle, "Done", tint = Color.Black, modifier = Modifier.size(24.dp))
                    } else {
                        Text(stepNumber.toString(), color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(title, color = if(isLocked) TextSecondary else TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            Text(description, color = TextSecondary, fontSize = 14.sp)
            
            if (stats != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(stats, color = SuccessColor, fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
            
            if (isActive && sampleCount != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Samples Collected: $sampleCount", color = WarningColor, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(16.dp))
            
            if (!isLocked) {
                if (extraContent != null) {
                    extraContent()
                    Spacer(modifier = Modifier.height(8.dp))
                }
                
                Button(
                    onClick = { if (isActive) onStop() else onStart() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isActive) ErrorColor else AccentColor
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(buttonText, color = Color.Black)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, "Locked", tint = Color.Gray, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Complete Step 1 first", color = Color.Gray, fontSize = 12.sp)
                }
            }
        }
    }
}
