/*
Copyright © 2025 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.media.RingtoneManager
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.telemetry.TelemetryViewModel
import com.example.telemetry.adas.AdasScreen
import com.example.telemetry.data.CarParameters
import com.example.telemetry.data.MapPoi
import com.example.telemetry.data.TelemetryState
import com.example.telemetry.data.VehicleDynamicState
import com.example.telemetry.data.WeatherMode
import kotlinx.coroutines.delay
import org.osmdroid.util.GeoPoint
import java.util.Calendar
import kotlin.math.*

// Color Palette - High Contrast Automotive
val BackgroundColor = Color(0xFF0A0A0A)
val SurfaceColor = Color(0xFF1C1C1C)
val PanelColor = Color(0xFF252525)
val AccentColor = Color(0xFF00E5FF) // Cyan for primary data
val WarningColor = Color(0xFFFFAB00)
val ErrorColor = Color(0xFFFF1744) // Used for high G-force/Braking
val SuccessColor = Color(0xFF00E676) // Used for Regen/Good status
val EngineChargeColor = Color(0xFFFF9800) // Orange for Thermal Charging
val AeroColor = Color(0xFF448AFF) // Blue for Aero
val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFAAAAAA)
val RainColor = Color(0xFF2979FF)
val IceColor = Color(0xFFE0F7FA)
val PurpleLight = Color(0xFFEA80FC) // New baseline color for HP/Torque

@Composable
fun TelemetryScreen(viewModel: TelemetryViewModel) {
    val state by viewModel.uiState.collectAsState()
    val profileNames by viewModel.profileNames.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    DisposableEffect(lifecycleOwner) {
        val activity = context.findActivity() ?: return@DisposableEffect onDispose {}

        val observer = LifecycleEventObserver { _, event ->
            val window = activity.window
            val layoutParams = window.attributes
            if (event == Lifecycle.Event.ON_RESUME) {
                layoutParams.screenBrightness = 0.8f // 80%
                window.attributes = layoutParams
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                layoutParams.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE // System default
                window.attributes = layoutParams
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val window = activity.window
            val layoutParams = window.attributes
            layoutParams.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = layoutParams
        }
    }

    // Initial calibration
    LaunchedEffect(Unit) {
        delay(1000)
        viewModel.calibrateSensors(setPitchOffset = true)
    }

    val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    val rotation = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0

    // Recalibrate vectors on rotation change
    LaunchedEffect(rotation) {
        delay(100)
        viewModel.setScreenRotation(rotation)
    }

    // Use rememberSaveable so the tab selection persists across configuration changes (rotation)
    var selectedTab by rememberSaveable { mutableIntStateOf(1) } // Default to Telemetry (1)
    
    // Hoisted state for TrajectoryView
    var trajAutoFollow by rememberSaveable { mutableStateOf(true) }
    var trajIsMapMode by rememberSaveable { mutableStateOf(true) }
    var trajIsGripMapMode by rememberSaveable { mutableStateOf(false) }
    
    // Hoisted state for Map Center/Zoom to persist across tab switches
    // We save lat/lon/zoom primitives to ensure saveability
    var mapCenterLat by rememberSaveable { mutableDoubleStateOf(0.0) }
    var mapCenterLon by rememberSaveable { mutableDoubleStateOf(0.0) }
    var mapZoom by rememberSaveable { mutableDoubleStateOf(18.0) }
    var mapHasState by rememberSaveable { mutableStateOf(false) }

    // Increased height for portrait to prevent cutting
    val navBarHeight = if (isLandscape) 60.dp else 90.dp 

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = SurfaceColor.copy(alpha = 0.95f),
                contentColor = TextPrimary,
                modifier = Modifier.height(navBarHeight)
            ) {
                NavigationBarItem(
                    modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Info, "Info", modifier = Modifier.size(24.dp)) },
                    label = { Text("Info", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentColor,
                        selectedTextColor = AccentColor,
                        indicatorColor = PanelColor,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
                NavigationBarItem(
                    modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.AvTimer, "Telemetry", modifier = Modifier.size(24.dp)) },
                    label = { Text("Telemetry", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentColor,
                        selectedTextColor = AccentColor,
                        indicatorColor = PanelColor,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
                NavigationBarItem(
                    modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Timeline, "Travel", modifier = Modifier.size(24.dp)) },
                    label = { Text("Travel", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentColor,
                        selectedTextColor = AccentColor,
                        indicatorColor = PanelColor,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
                NavigationBarItem(
                    modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.CameraAlt, "ADAS", modifier = Modifier.size(24.dp)) },
                    label = { Text("ADAS", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentColor,
                        selectedTextColor = AccentColor,
                        indicatorColor = PanelColor,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
                NavigationBarItem(
                    modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Build, "Identify", modifier = Modifier.size(24.dp)) },
                    label = { Text("Identify", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentColor,
                        selectedTextColor = AccentColor,
                        indicatorColor = PanelColor,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
                NavigationBarItem(
                    modifier = Modifier.fillMaxHeight().padding(top = 8.dp),
                    selected = selectedTab == 5,
                    onClick = { selectedTab = 5 },
                    icon = { Icon(Icons.Default.Settings, "Settings", modifier = Modifier.size(24.dp)) },
                    label = { Text("Settings", fontSize = 10.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentColor,
                        selectedTextColor = AccentColor,
                        indicatorColor = PanelColor,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
            }
        },
        containerColor = BackgroundColor
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = 0.dp, 
                    start = paddingValues.calculateStartPadding(LocalLayoutDirection.current),
                    end = paddingValues.calculateEndPadding(LocalLayoutDirection.current),
                    bottom = paddingValues.calculateBottomPadding()
                )
        ) {
            // "ADAS Shall continue also when out of the sheet"
            // We keep AdasScreen in the composition but hidden when not selected.
            // When hidden, we set alpha to 0 and zIndex to -1.
            val adasVisible = selectedTab == 3
            
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (adasVisible) 1f else 0f)
                    .zIndex(if (adasVisible) 1f else -1f)
            ) {
                AdasScreen(state.carParameters)
            }
            
            if (!adasVisible) {
                when (selectedTab) {
                    0 -> InfoScreenContent(state = state)
                    1 -> DashboardScreenContent(viewModel, state, context)
                    2 -> TrajectoryView(
                        state = state,
                        onResetStats = { viewModel.resetTripStats() },
                        autoFollow = trajAutoFollow,
                        onAutoFollowChange = { trajAutoFollow = it },
                        isMapMode = trajIsMapMode,
                        onMapModeChange = { trajIsMapMode = it },
                        isGripMapMode = trajIsGripMapMode,
                        onGripMapModeChange = { trajIsGripMapMode = it },
                        mapCenter = if (mapHasState) GeoPoint(mapCenterLat, mapCenterLon) else null,
                        mapZoom = if (mapHasState) mapZoom else null,
                        onMapStateChange = { center, zoom ->
                            mapCenterLat = center.latitude
                            mapCenterLon = center.longitude
                            mapZoom = zoom
                            mapHasState = true
                        },
                        onUserInteraction = {
                            if (trajAutoFollow) {
                                trajAutoFollow = false
                            }
                        },
                        onUpdatePois = { viewModel.updatePois(it) },
                        onTogglePois = { viewModel.togglePoiVisibility() }
                    )
                    // 3 is ADAS, handled above
                    4 -> IdentificationScreenContent(viewModel = viewModel, state = state)
                    5 -> SettingsScreenContent(
                        currentParams = state.carParameters,
                        onSave = { newParams -> viewModel.updateCarParameters(newParams) },
                        onReset = { viewModel.resetCarParameters() },
                        onSaveProfile = { name -> viewModel.saveProfile(name) },
                        onLoadProfile = { name -> viewModel.loadProfile(name) },
                        onDeleteProfile = { name -> viewModel.deleteProfile(name) },
                        profileNames = profileNames
                    )
                }
            }
        }
    }
}

@Composable
fun InfoScreenContent(state: TelemetryState) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        CopyrightNotice()
        Spacer(modifier = Modifier.height(16.dp))
        
        Text("Instructions", color = TextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        
        Card(colors = CardDefaults.cardColors(containerColor = PanelColor), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("How to Use", color = AccentColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                InstructionStep("1", "Setup Car Data", "Go to Settings on the Telemetry Dashboard and enter your vehicle's specifications (Mass, Drag Coefficient, etc.) for accurate physics calculations.")
                InstructionStep("2", "Mount Device", "Securely mount your phone in the car. It should not move while driving.")
                InstructionStep("3", "Calibrate", "Park on a level surface. Press the 'CAL' button on the Telemetry Dashboard to zero the sensors.")
                InstructionStep("4", "Identify", "Use the 'Identify' tab to perform advanced calibration for terrain slope estimation.")
                InstructionStep("5", "Drive", "The app will calculate forces, power, and fuel consumption in real-time.")
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp))

        // Live Debug Data (Car Frame)
        Card(colors = CardDefaults.cardColors(containerColor = PanelColor), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Live Sensor Data (Car Frame)", color = TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                
                DebugRow("Pitch (Road)", "%.1f°".format(state.orientation[1]))
                DebugRow("Roll (Road)", "%.1f°".format(state.orientation[2]))
                DebugRow("Yaw (Road)", "%.1f°".format(state.orientation[0]))
                
                Spacer(modifier = Modifier.height(8.dp))
                Text("Suspension (Simulated)", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                DebugRow("Pitch", "%.2f°".format(state.dynamics.suspensionPitchDeg))
                DebugRow("Roll", "%.2f°".format(state.dynamics.suspensionRollDeg))
                
                Spacer(modifier = Modifier.height(16.dp))
                Text("Acceleration (G)", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                DebugRow("X (Lateral)", "%.2f".format(state.acceleration.x / 9.81f))
                DebugRow("Y (Longitudinal)", "%.2f".format(state.acceleration.y / 9.81f))
                DebugRow("Z (Vertical)", "%.2f".format(state.acceleration.z / 9.81f))
                
                Spacer(modifier = Modifier.height(16.dp))
                Text("Gravity Vector (G)", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                DebugRow("X", "%.2f".format(state.gravity.x / 9.81f))
                DebugRow("Y", "%.2f".format(state.gravity.y / 9.81f))
                DebugRow("Z", "%.2f".format(state.gravity.z / 9.81f))
            }
        }
    }
}

@Composable
fun InstructionStep(step: String, title: String, description: String) {
    Row(modifier = Modifier.padding(bottom = 8.dp)) {
        Text(
            text = "$step.",
            color = AccentColor,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            modifier = Modifier.padding(end = 8.dp)
        )
        Column {
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(description, color = TextSecondary, fontSize = 14.sp)
        }
    }
}

@Composable
fun DebugRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextSecondary, fontSize = 16.sp)
        Text(value, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
    }
}

@Composable
fun DashboardScreenContent(
    viewModel: TelemetryViewModel,
    state: TelemetryState,
    context: Context
) {
    var showTestDialog by remember { mutableStateOf(false) }

    val yellowZoneThreshold = 0.9f
    var wasInYellowZone by remember { mutableStateOf(false) }

    LaunchedEffect(state.dynamics.wheels) {
        val isInYellowZone = state.dynamics.wheels.any { it.loadRatio > yellowZoneThreshold }
        if (isInYellowZone && !wasInYellowZone) {
            try {
                val notification = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val r = RingtoneManager.getRingtone(context, notification)
                r.play()
            } catch (_: Exception) {
            }
        }
        @Suppress("ASSIGNED_VALUE_IS_NEVER_READ")
        wasInYellowZone = isInYellowZone
    }

    Box(modifier = Modifier.fillMaxSize()) {
        TelemetryDashboard(
            state = state,
            onTestClick = { showTestDialog = true },
            onCalibrateClick = { viewModel.calibrateSensors(setPitchOffset = true) },
            onFilterChanged = { viewModel.setFilterCutoff(it) },
            onTestModeChanged = { viewModel.setTestMode(it) },
            onParkingBrakeToggle = { viewModel.toggleParkingBrake() },
            onWeatherClick = { viewModel.cycleWeatherMode() }
        )

        if (showTestDialog) {
            TestValuesDialog(
                currentSpeed = state.manualSpeedKmh,
                onDismiss = { showTestDialog = false },
                onSave = { newSpeed ->
                    viewModel.setManualSpeed(newSpeed)
                    showTestDialog = false
                }
            )
        }
    }
}

@Composable
fun TelemetryDashboard(
    state: TelemetryState,
    onTestClick: () -> Unit,
    onCalibrateClick: () -> Unit,
    onFilterChanged: (Float) -> Unit,
    onTestModeChanged: (Boolean) -> Unit,
    onParkingBrakeToggle: () -> Unit,
    onWeatherClick: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(modifier = Modifier.fillMaxSize().background(BackgroundColor)) {
        if (isLandscape) {
            Row(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                // Left Pane: Stats & Controls
                Column(
                    modifier = Modifier
                        .weight(0.40f)
                        .fillMaxHeight()
                        .padding(end = 4.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ControlPanel(
                        state = state, 
                        onTestClick = onTestClick, 
                        onCalibrateClick = onCalibrateClick, 
                        onFilterChanged = onFilterChanged, 
                        onTestModeChanged = onTestModeChanged, 
                        onParkingBrakeToggle = onParkingBrakeToggle,
                        onWeatherClick = onWeatherClick,
                        compactMode = true
                    )
                    Spacer(Modifier.weight(1f))
                }
                
                // Right Pane: G-Force & Wheels
                Box(
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxHeight()
                        .background(PanelColor, RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFF333333), RoundedCornerShape(16.dp))
                        .padding(4.dp)
                ) {
                    GForceAndWheelsDisplay(state = state)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ControlPanel(
                    state = state, 
                    onTestClick = onTestClick, 
                    onCalibrateClick = onCalibrateClick, 
                    onFilterChanged = onFilterChanged, 
                    onTestModeChanged = onTestModeChanged, 
                    onParkingBrakeToggle = onParkingBrakeToggle,
                    onWeatherClick = onWeatherClick,
                    compactMode = false
                )
                
                // Center Stage for Portrait
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    GForceAndWheelsDisplay(state = state)
                }
                
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ControlPanel(
    state: TelemetryState,
    onTestClick: () -> Unit,
    onCalibrateClick: () -> Unit,
    onFilterChanged: (Float) -> Unit,
    onTestModeChanged: (Boolean) -> Unit,
    onParkingBrakeToggle: () -> Unit,
    onWeatherClick: () -> Unit,
    compactMode: Boolean
) {
    val focusManager = LocalFocusManager.current
    val speedFontSize = if (compactMode) 48.sp else 64.sp // Further reduced
    val speedLineHeight = if (compactMode) 48.sp else 64.sp

    Column(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
        // 1. Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // LPF Input
            var textValue by remember { mutableStateOf(state.filterCutoffHz.toString()) }
            BasicTextField(
                value = textValue,
                onValueChange = { newText: String ->
                    textValue = newText
                    newText.toFloatOrNull()?.let { onFilterChanged(it) }
                },
                textStyle = TextStyle(color = AccentColor, fontSize = 12.sp, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                singleLine = true,
                modifier = Modifier
                    .width(32.dp)
                    .height(24.dp)
                    .background(SurfaceColor, RoundedCornerShape(4.dp))
                    .border(1.dp, TextSecondary, RoundedCornerShape(4.dp))
                    .wrapContentHeight(Alignment.CenterVertically)
            )
            Text("Hz", color = TextSecondary, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 2.dp))

            // SIM Toggle
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SIM", color = if(state.isTestModeEnabled) AccentColor else TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Switch(
                    checked = state.isTestModeEnabled,
                    onCheckedChange = onTestModeChanged,
                    colors = SwitchDefaults.colors(checkedThumbColor = AccentColor, checkedTrackColor = AccentColor.copy(alpha = 0.3f)),
                    modifier = Modifier.scale(0.6f)
                )
                if (state.isTestModeEnabled) {
                    Button(onClick = onTestClick, modifier = Modifier.height(24.dp), colors = ButtonDefaults.buttonColors(containerColor = AccentColor), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("SET", fontSize = 8.sp, color = Color.Black) }
                }
            }

            // CAL Button
            Button(
                onClick = onCalibrateClick,
                colors = ButtonDefaults.buttonColors(containerColor = WarningColor),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.height(24.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text("CAL", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }

            // Parking Brake
            Button(
                onClick = onParkingBrakeToggle,
                colors = ButtonDefaults.buttonColors(containerColor = if (state.isParkingBrakeEnabled) ErrorColor else PanelColor),
                shape = CircleShape,
                modifier = Modifier.size(32.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("P", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
        }

        Spacer(Modifier.height(4.dp))

        // 2. Speed, Gear, Battery
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Bottom
        ) {
            val speedKmh = state.dynamics.speedMs * 3.6f
            
            // Weather Button
            val weatherIcon = when(state.weatherMode) {
                WeatherMode.DRY -> Icons.Default.WaterDrop 
                WeatherMode.RAIN -> Icons.Default.WaterDrop
                WeatherMode.ICE -> Icons.Default.AcUnit
            }
            val weatherColor = when(state.weatherMode) {
                WeatherMode.DRY -> TextSecondary.copy(alpha=0.3f)
                WeatherMode.RAIN -> RainColor
                WeatherMode.ICE -> IceColor
            }
            
            IconButton(onClick = onWeatherClick, modifier = Modifier.size(48.dp).padding(bottom=8.dp)) {
                Icon(weatherIcon, "Weather", tint = weatherColor, modifier = Modifier.size(36.dp))
            }

            Spacer(Modifier.width(8.dp))
            
            // Speed + Unit
            Row(verticalAlignment = Alignment.Bottom) {
                val maxSpeed = state.carParameters.maxSpeedKmh
                val speedColor = if (state.isTestModeEnabled) Color.Magenta 
                else if (maxSpeed > 0 && speedKmh > maxSpeed * 0.9f) ErrorColor 
                else if (maxSpeed > 0 && speedKmh > maxSpeed * 0.7f) WarningColor 
                else SuccessColor

                Text(
                    text = "${speedKmh.toInt()}",
                    color = speedColor,
                    fontSize = speedFontSize,
                    fontWeight = FontWeight.Black,
                    style = MaterialTheme.typography.displayLarge,
                    lineHeight = speedLineHeight,
                    modifier = Modifier.offset(y = 4.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(text = "km/h", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            }
            
            Spacer(Modifier.width(16.dp))
            
            // Gear
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Gear",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .border(2.dp, TextSecondary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.dynamics.currentGear.toString(),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            
            Spacer(Modifier.width(12.dp))
            
            // Battery Indicator (Bigger)
            if (state.carParameters.hasElectricMotor) {
                BatteryIndicator(
                    percent = state.batteryChargePercent,
                    minUsablePercent = state.carParameters.minBatteryChargeForAssistPercent,
                    isRegenerating = state.dynamics.isBatteryRegenerating,
                    isAssisting = state.dynamics.isBatteryAssisting,
                    isEngineCharging = state.dynamics.isEngineCharging
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // 3. Power and Torque Bars
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            val hasICE = state.carParameters.hasInternalCombustionEngine
            val totalMaxPower = if (hasICE) state.carParameters.maxPowerHp + state.carParameters.maxBatteryPowerHp else state.carParameters.maxBatteryPowerHp
            val batteryHP = state.dynamics.batteryPowerKw * 1.341f // Signed HP (positive = discharge, negative = charge)
            val thermalHP = state.dynamics.powerHp
            
            PowerBar(
                thermalPower = thermalHP, 
                electricPower = batteryHP, 
                maxPower = totalMaxPower,
                hasICE = hasICE
            )
            
            Spacer(Modifier.height(4.dp))
            
            val totalMaxTorque = if (hasICE) state.carParameters.maxTorqueNm + state.carParameters.maxBatteryTorqueNm else state.carParameters.maxBatteryTorqueNm
            val electricTorqueEstimate = state.dynamics.electricTorqueNm
            
            TorqueBar(
                thermalTorque = state.dynamics.torqueNm, 
                electricTorque = electricTorqueEstimate, 
                maxTorque = totalMaxTorque,
                hasICE = hasICE
            )
        }
        
        Spacer(Modifier.height(8.dp))

        // 4. Stats: Overtake & Fuel (Bigger Labels/Numbers)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
             // Overtake Time
             Column(horizontalAlignment = Alignment.CenterHorizontally) {
                 Text("OVERTAKE", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) // Increased label size
                 if (state.dynamics.overtakeTimeSeconds > 0 && state.dynamics.overtakeTimeSeconds < 60) {
                     val overtakeColor = if (state.dynamics.overtakeTimeSeconds > 8.0) Color.Red else if (state.dynamics.overtakeTimeSeconds > 5.0) WarningColor else Color.White
                     Text(
                         text = "%.1fs".format(state.dynamics.overtakeTimeSeconds),
                         color = overtakeColor,
                         fontSize = 24.sp, // Increased number size
                         fontWeight = FontWeight.Bold
                     )
                 } else {
                     Text("-.-", color = TextSecondary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                 }
             }

            // Fuel/Cost
            if (state.carParameters.hasInternalCombustionEngine) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val speedKmh = state.dynamics.speedMs * 3.6f
                    if (speedKmh > 1) {
                        val costPer100km = state.dynamics.instantFuelConsumptionL100km * state.carParameters.fuelPriceEurosPerLiter
                        val costColor = if (costPer100km > 20) Color.Red else if (costPer100km > 12) WarningColor else SuccessColor
                        Text("COST / 100km", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("€%.1f".format(costPer100km), color = costColor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text("FUEL / Hour", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        val consumption = state.dynamics.instantFuelConsumptionLitersPerHour
                        val fuelColor = if (consumption > 5) WarningColor else SuccessColor
                        Text("%.1f L".format(consumption), color = fuelColor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (state.carParameters.hasElectricMotor) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val speedKmh = state.dynamics.speedMs * 3.6f
                    if (speedKmh > 1) {
                        val costPer100km = state.dynamics.instantEnergyConsumptionKwh100km * state.carParameters.energyPriceEurosPerKwh
                        val costColor = if (costPer100km > 5) Color.Red else if (costPer100km > 3) WarningColor else SuccessColor
                        Text("COST / 100km", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("€%.1f".format(costPer100km), color = costColor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text("Energy / 100km", color = TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        val consumption = state.dynamics.instantEnergyConsumptionKwh100km
                        Text("%.1f kWh".format(consumption), color = WarningColor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun BatteryIndicator(
    percent: Float, 
    minUsablePercent: Float,
    isRegenerating: Boolean, 
    isAssisting: Boolean, 
    isEngineCharging: Boolean
) {
    val isIdle = !isRegenerating && !isEngineCharging && !isAssisting
    val color = when {
        isRegenerating -> SuccessColor
        isEngineCharging -> EngineChargeColor
        isAssisting -> AccentColor
        percent < 20 -> ErrorColor
        else -> Color.Gray
    }
    
    // Calculate display percent based on usable range
    val displayPercent = if (percent < minUsablePercent) 0f 
                         else ((percent - minUsablePercent) / (100f - minUsablePercent) * 100f).coerceIn(0f, 100f)

    val infiniteTransition = rememberInfiniteTransition(label = "battery")
    val alpha by infiniteTransition.animateFloat(
        initialValue = if (isIdle) 1.0f else 0.2f, // No flash if idle
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )
    
    // Increased sizes
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("hybrid", color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isRegenerating || isEngineCharging) {
                Icon(Icons.Default.Bolt, "Charge", tint = color.copy(alpha = alpha), modifier = Modifier.size(24.dp))
            } else {
                Spacer(Modifier.size(24.dp))
            }
            
            Box(
                modifier = Modifier
                    .width(48.dp) // Bigger width
                    .height(24.dp) // Bigger height
                    .border(2.dp, TextSecondary, RoundedCornerShape(4.dp))
                    .padding(3.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(displayPercent / 100f)
                        .background(color, RoundedCornerShape(2.dp))
                )
            }

            if (isAssisting) {
                Icon(Icons.Default.ArrowUpward, "Assist", tint = AccentColor.copy(alpha = alpha), modifier = Modifier.size(24.dp))
            } else {
                Spacer(Modifier.size(24.dp))
            }
        }
        Text(
            text = "${displayPercent.toInt()}%",
            color = if (isIdle) TextPrimary else color,
            fontSize = 18.sp, // Bigger text
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun GForceAndWheelsDisplay(state: TelemetryState) {
    val dynamics = state.dynamics
    val mass = state.carParameters.massKg + state.carParameters.driverWeightKg
    val density = LocalDensity.current
    
    // Orientation - Use the "Road" Orientation from dynamics now
    // Or stick to state.orientation for raw? The user wants "real car axes" (slope). 
    // VehicleDynamicState now has pitchDeg and rollDeg as ROAD angles.
    val roadPitch = state.dynamics.pitchDeg
    val roadRoll = state.dynamics.rollDeg
    // Yaw is not filtered by suspension (yet), so take from raw or dynamics
    val roadYaw = state.dynamics.headingDeg
    
    // Zoom State
    var zoomScale by remember { mutableFloatStateOf(1f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black, RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    zoomScale = (zoomScale * zoom).coerceIn(1f, 5f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val width = maxWidth
        val height = maxHeight
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val sizeMin = if (isLandscape) height * 1.1f else if (width < height) width else height
        
        val radiusDp = (sizeMin / 2)
        val radiusPx = with(density) { radiusDp.toPx() }
        
        val maxG = 0.6f 
        val pixelsPerG = radiusPx / maxG
        
        // 1. The G-Force Meter (Background)
        Box(
            modifier = Modifier.fillMaxSize(), 
            contentAlignment = Alignment.Center
        ) {
            GForceMeter(dynamics, mass, radiusPx, maxG, zoomScale)
        }
        
        // 2. Wheels at the absolute corners of the container
        Box(modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) { WheelView(dynamics.wheels.find { it.id == "FL" }, mass, pixelsPerG * zoomScale) }
        Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) { WheelView(dynamics.wheels.find { it.id == "FR" }, mass, pixelsPerG * zoomScale) }
        Box(modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)) { WheelView(dynamics.wheels.find { it.id == "RL" }, mass, pixelsPerG * zoomScale) }
        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) { WheelView(dynamics.wheels.find { it.id == "RR" }, mass, pixelsPerG * zoomScale) }

        // 3. G-Force Text (Decentered)
        val latG = dynamics.carLatAccel / 9.81f
        val longG = dynamics.carLongAccel / 9.81f
        
        val latColor = if (abs(latG) > 0.6f) ErrorColor else if (abs(latG) > 0.4f) WarningColor else Color.White
        val longColor = if (abs(longG) > 0.6f) ErrorColor else if (abs(longG) > 0.4f) WarningColor else Color.White

        Text("LAT: %.2f G".format(latG), color = latColor, fontSize = 16.sp, fontWeight = FontWeight.Bold, 
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp))
            
        Text("LON: %.2f G".format(longG), color = longColor, fontSize = 16.sp, fontWeight = FontWeight.Bold, 
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))

        // 4. Orientation Info
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 65.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Main Road Angles
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val pAbs = abs(roadPitch)
                val pColor = if (pAbs > 10) ErrorColor else if (pAbs > 5) WarningColor else TextSecondary
                val rAbs = abs(roadRoll)
                val rColor = if (rAbs > 10) ErrorColor else if (rAbs > 5) WarningColor else TextSecondary

                Text("P: %.1f°".format(roadPitch), color = pColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("R: %.1f°".format(roadRoll), color = rColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Y: %.0f°".format(roadYaw), color = TextSecondary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            // Suspension Correction Angles
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top=4.dp)) {
                Text(
                    "ΔP: %.1f°".format(dynamics.suspensionPitchDeg),
                    color = AccentColor.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal
                )
                Text(
                    "ΔR: %.1f°".format(dynamics.suspensionRollDeg),
                    color = AccentColor.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal
                )
            }
        }


        // 5. Legend
        val legendAlignment = if (isLandscape) Alignment.CenterEnd else Alignment.CenterEnd
        val legendPaddingEnd = if (isLandscape) 90.dp else 16.dp 

        Column(
            modifier = Modifier
                .align(legendAlignment)
                .padding(end = legendPaddingEnd)
                .background(Color.Black.copy(alpha=0.6f), RoundedCornerShape(4.dp))
                .padding(4.dp)
        ) {
            LegendItem(color = ErrorColor, text = "Measured")
            LegendItem(color = Color.Gray, text = "Kinematic")
            LegendItem(color = AccentColor, text = "Friction")
            LegendItem(color = SuccessColor, text = "Gravity")
            LegendItem(color = AeroColor, text = "Aero")
            LegendItem(color = Color.Red.copy(alpha = 0.5f), text = "Limit Envelope")
        }
    }
}

@Composable
fun GForceMeter(dynamics: VehicleDynamicState, massKg: Float, radiusPixels: Float, maxG: Float, zoom: Float) {
    val accelX = dynamics.carLatAccel // Kinematic
    val accelY = dynamics.carLongAccel // Kinematic
    val textPaint = remember { Paint().apply { this.color = TextSecondary.toArgb(); textSize = 32f; textAlign = Paint.Align.CENTER; isAntiAlias = true } }
    
    // Gravity components (W) - Now correctly from depurated Road Angles
    val gravityLong = dynamics.gravityForceLong / massKg
    val gravityLat = dynamics.gravityForceLat / massKg
    
    // Apparent (Measured) = Kinematic - W
    val appLat = accelX - gravityLat
    val appLong = accelY - gravityLong

    Canvas(modifier = Modifier.fillMaxSize()) {
        val centerX = size.width / 2
        val centerY = size.height / 2
        val scaleFactor = (radiusPixels / (maxG * 9.81f)) * zoom

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF202020), Color(0xFF000000)),
                center = Offset(centerX, centerY),
                radius = radiusPixels
            ),
            radius = radiusPixels,
        )
        
        // Grid rings
        val ringStepG = 0.25f
        var currentRingG = ringStepG
        while (currentRingG * 9.81f * scaleFactor < radiusPixels * 1.5f) { 
             val r = currentRingG * 9.81f * scaleFactor
             if (r <= radiusPixels) {
                 drawCircle(Color.Gray.copy(alpha = 0.3f), r, style = Stroke(width = 2f))
                 drawContext.canvas.nativeCanvas.drawText("${currentRingG}G", centerX, centerY - r + 20, textPaint)
             }
             currentRingG += ringStepG
        }
        
        // --- Draw Limit Envelope (Polygon) ---
        if (dynamics.limitApparentAccelPolygon.isNotEmpty()) {
            val path = Path()
            dynamics.limitApparentAccelPolygon.forEachIndexed { index, point ->
                // Point is in G. Scale to Pixels.
                // Point Y is Up in physics (accel), so Up on screen (-Y).
                val px = centerX + (point.x * 9.81f * scaleFactor)
                val py = centerY - (point.y * 9.81f * scaleFactor)
                if (index == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            
            drawPath(path, Color.Red.copy(alpha = 0.3f), style = Stroke(width = 4f))
            drawPath(path, Color.Red.copy(alpha = 0.1f)) // Fill slightly
        }

        // Crosshairs
        drawLine(Color.Gray.copy(alpha = 0.2f), Offset(centerX, centerY - radiusPixels), Offset(centerX, centerY + radiusPixels), strokeWidth = 2f)
        drawLine(Color.Gray.copy(alpha = 0.2f), Offset(centerX - radiusPixels, centerY), Offset(centerX + radiusPixels, centerY), strokeWidth = 2f)

        fun drawVector(ax: Float, ay: Float, color: Color, width: Float, tipColor: Color = color) {
            val endX = centerX + (ax * scaleFactor)
            val endY = centerY - (ay * scaleFactor) 
            drawLine(color, Offset(centerX, centerY), Offset(endX, endY), strokeWidth = width, cap = StrokeCap.Round)
            drawCircle(tipColor, width, Offset(endX, endY))
        }

        // Draw Vectors
        // Kinematic (Grey)
        drawVector(accelX, accelY, Color.Gray, 6f, Color.Gray) 
        
        // Measured (Red) - Thicker - This is the "Apparent" accel
        drawVector(appLat, appLong, ErrorColor, 10f, ErrorColor) 

        // Other forces
        val frictionLong = dynamics.frictionForceLong / massKg
        val frictionLat = dynamics.frictionForceLat / massKg
        val aeroLong = dynamics.aeroForceLong / massKg
        val aeroLat = 0f 
        
        drawVector(aeroLat, aeroLong, AeroColor.copy(alpha = 0.8f), 4f)
        drawVector(frictionLat, frictionLong, AccentColor.copy(alpha = 0.7f), 4f)
        drawVector(gravityLat, gravityLong, SuccessColor.copy(alpha = 0.5f), 3f)
    }
}

@Composable
fun SuspensionBar(load: Float, maxLoad: Float, height: Dp = 80.dp) {
    val ratio = (load / maxLoad).coerceIn(0f, 1f)
    Box(modifier = Modifier
        .width(8.dp)
        .height(height)
        .background(Color.Gray.copy(alpha=0.5f), RoundedCornerShape(2.dp))
        .border(1.dp, Color.DarkGray, RoundedCornerShape(2.dp)),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(ratio)
            .background(Color.Yellow)
        )
    }
}

@Composable
fun WheelView(wheel: com.example.telemetry.data.WheelState?, massKg: Float, pixelsPerG: Float) {
    if (wheel == null) return
    val loadRatioColor = if (wheel.loadRatio > 0.97f) ErrorColor else if (wheel.loadRatio > 0.9f) WarningColor else SuccessColor
    val forceVectorColor = AccentColor
    
    val isLeft = wheel.id.endsWith("L")
    val isRight = wheel.id.endsWith("R")
    
    val staticLoad = (massKg * 9.81f) / 4f
    val maxLoad = staticLoad * 2.5f

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (isRight) {
                SuspensionBar(load = wheel.verticalLoad, maxLoad = maxLoad)
            }

            Box(
                modifier = Modifier
                    .size(width = 60.dp, height = 80.dp)
                    .background(Color(0xFF181818), RoundedCornerShape(8.dp))
                    .border(2.dp, if(wheel.loadRatio > 0.95) ErrorColor else Color(0xFF444444), RoundedCornerShape(8.dp)), 
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2
                    val cy = size.height / 2
                    
                    val accelX = wheel.lateralForce / massKg
                    val accelY = wheel.longitudinalForce / massKg
                    
                    val gX = accelX / 9.81f
                    val gY = accelY / 9.81f
                    
                    val dx = gX * pixelsPerG
                    val dy = -gY * pixelsPerG 
                    
                    val maxLen = size.width / 2 - 4
                    val len = sqrt(dx*dx + dy*dy)
                    var drawDx = dx
                    var drawDy = dy
                    if (len > maxLen) {
                        val scale = maxLen / len
                        drawDx *= scale
                        drawDy *= scale
                    }

                    drawCircle(Color.Gray, 3f, Offset(cx, cy)) 
                    
                    if (len > 1) { 
                        drawLine(
                            color = forceVectorColor, 
                            start = Offset(cx, cy), 
                            end = Offset(cx + drawDx, cy + drawDy), 
                            strokeWidth = 4f, 
                            cap = StrokeCap.Round
                        )
                        drawCircle(forceVectorColor, 3f, Offset(cx + drawDx, cy + drawDy))
                    }
                }
                
                if(wheel.isRegenActive) {
                    Text("R", color = SuccessColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp))
                }
            }

            if (isLeft) {
                SuspensionBar(load = wheel.verticalLoad, maxLoad = maxLoad)
            }
        }
        Text(
            text = "${(wheel.verticalLoad).toInt()}N",
            color = TextSecondary,
            fontSize = 12.sp
        )
        Text(
            text = "${(wheel.loadRatio * 100).toInt()}%", 
            color = loadRatioColor, 
            fontSize = 14.sp, 
            fontWeight = FontWeight.Bold
        ) 
    }
}

@Composable
fun PowerBar(thermalPower: Float, electricPower: Float, maxPower: Float, hasICE: Boolean) {
    // electricPower is signed. Positive = Power, Negative = Recharge.
    val electricDischarge = max(0f, electricPower)
    val electricCharge = max(0f, -electricPower)

    val totalPowerOut = thermalPower + electricDischarge
    val totalPowerVal = if (electricCharge > 0 && thermalPower < 1f) -electricCharge else totalPowerOut

    Column(horizontalAlignment = Alignment.Start) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = "PWR", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(text = "${totalPowerVal.toInt()} HP", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
            // Background
            drawRoundRect(color = Color(0xFF333333), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f))

            if (electricCharge > 0 && thermalPower < 1f) {
                // REGENERATION state (Pure Braking or Coasting): Only draw the green bar
                val chargeRatio = (electricCharge / maxPower).coerceIn(0f, 1f)
                drawRoundRect(color = SuccessColor, size = size.copy(width = size.width * chargeRatio), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f))
            } else {
                // POWER OUTPUT state (Driving, even if charging battery in background)
                val powerRatio = (totalPowerOut / maxPower).coerceIn(0f, 1f)
                val thermalRatio = if (hasICE) (thermalPower / maxPower).coerceIn(0f, 1f) else 0f

                val loadColor = if (powerRatio > 0.9f) ErrorColor else if (powerRatio > 0.7f) WarningColor else PurpleLight
                val electricColor = if (!hasICE) loadColor else AccentColor

                // Thermal Part (Only if ICE)
                if (hasICE && thermalRatio > 0) {
                    drawRoundRect(color = loadColor, size = size.copy(width = size.width * thermalRatio), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f))
                }

                // Electric Part (Stacked if ICE, Main if EV)
                if (electricDischarge > 0) {
                    val electricWidth = (electricDischarge / maxPower) * size.width
                    val startX = if (hasICE) size.width * thermalRatio else 0f
                    // Avoid drawing outside
                    val drawWidth = min(electricWidth, size.width - startX)
                    if (drawWidth > 0) {
                        drawRoundRect(
                            color = electricColor,
                            topLeft = Offset(startX, 0f),
                            size = size.copy(width = drawWidth),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TorqueBar(thermalTorque: Float, electricTorque: Float, maxTorque: Float, hasICE: Boolean) {
    // electricTorque is signed
    val electricDrive = max(0f, electricTorque)
    val electricRegen = max(0f, -electricTorque)

    val totalTorqueOut = thermalTorque + electricDrive
    val totalTorqueVal = if (electricRegen > 0 && thermalTorque < 1f) -electricRegen else totalTorqueOut

    Column(horizontalAlignment = Alignment.Start) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = "TRQ", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(text = "${abs(totalTorqueVal).toInt()} Nm", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
            drawRoundRect(color = Color(0xFF333333), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f))

            if (electricRegen > 0 && thermalTorque < 1f) {
                // REGENERATION state (Pure Braking): Only draw the green bar
                val regenRatio = (electricRegen / maxTorque).coerceIn(0f, 1f)
                drawRoundRect(color = SuccessColor, size = size.copy(width = size.width * regenRatio), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f))
            } else {
                // POWER OUTPUT state (Driving)
                val torqueRatio = (totalTorqueOut / maxTorque).coerceIn(0f, 1f)
                val thermalRatio = if (hasICE) (thermalTorque / maxTorque).coerceIn(0f, 1f) else 0f

                val loadColor = if (torqueRatio > 0.9f) ErrorColor else if (torqueRatio > 0.7f) WarningColor else PurpleLight
                val electricColor = if (!hasICE) loadColor else AccentColor
                // Thermal
                if (hasICE && thermalRatio > 0) {
                    drawRoundRect(color = loadColor, size = size.copy(width = size.width * thermalRatio), cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f))
                }

                // Electric
                if (electricDrive > 0) {
                    val electricWidth = (electricDrive / maxTorque) * size.width
                    val startX = if (hasICE) size.width * thermalRatio else 0f
                    val drawWidth = min(electricWidth, size.width - startX)
                    if (drawWidth > 0) {
                        drawRoundRect(
                            color = electricColor,
                            topLeft = Offset(startX, 0f),
                            size = size.copy(width = drawWidth),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                        )
                    }
                }
            }
        }
    }
}


@Composable
fun LegendItem(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 0.dp)) {
        Box(modifier = Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(4.dp))
        Text(text, color = TextSecondary, fontSize = 8.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun CopyrightNotice() {
    val currentYear = Calendar.getInstance().get(Calendar.YEAR)
    val notice = "Copyright © $currentYear Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited."
    Text(
        text = notice,
        color = TextSecondary.copy(alpha = 0.4f),
        fontSize = 12.sp,
        lineHeight = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(8.dp)
    )
}

@Composable
fun TestValuesDialog(currentSpeed: Float, onDismiss: () -> Unit, onSave: (Float) -> Unit) {
    var speed by remember { mutableStateOf(currentSpeed.toString()) }
    Dialog(onDismissRequest = onDismiss) {
        Card(modifier = Modifier.padding(16.dp), colors = CardDefaults.cardColors(containerColor = SurfaceColor)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Set Test Data", color = TextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(16.dp))
                SettingsTextField(label = "Manual Speed (km/h)", value = speed, onValueChange = { speed = it })
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { onSave(speed.toFloatOrNull() ?: currentSpeed) }, colors = ButtonDefaults.buttonColors(containerColor = AccentColor)) { Text("Save", color = Color.Black) }
                }
            }
        }
    }
}

@Composable
fun TrajectoryView(
    state: TelemetryState,
    onResetStats: () -> Unit,
    autoFollow: Boolean,
    onAutoFollowChange: (Boolean) -> Unit,
    isMapMode: Boolean,
    onMapModeChange: (Boolean) -> Unit,
    isGripMapMode: Boolean,
    onGripMapModeChange: (Boolean) -> Unit,
    mapCenter: GeoPoint? = null,
    mapZoom: Double? = null,
    onMapStateChange: ((GeoPoint, Double) -> Unit)? = null,
    onUserInteraction: (() -> Unit)? = null,
    onUpdatePois: (List<MapPoi>) -> Unit,
    onTogglePois: () -> Unit // Added
) {
    val trajectory = state.trajectory
    val stops = state.stops
    val laps = state.laps
    val currentLapStartTime = state.currentLapStartTime
    val tripStats = state.tripStats

    var scale by remember { mutableFloatStateOf(1f) }
    var rotationX by remember { mutableFloatStateOf(0f) }
    var rotationZ by remember { mutableFloatStateOf(0f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val bounds = remember(trajectory.size) {
        if (trajectory.isEmpty()) Rect(0f, 0f, 0f, 0f) else {
            val minX = trajectory.minOf { it.x }; val maxX = trajectory.maxOf { it.x }
            val minY = trajectory.minOf { it.y }; val maxY = trajectory.maxOf { it.y }
            val width = max(maxX - minX, 10f); val height = max(maxY - minY, 10f)
            Rect(minX, minY, minX + width, minY + height)
        }
    }
    
    val currentTime = System.currentTimeMillis()
    val elapsedSeconds = if (currentLapStartTime > 0) (currentTime - currentLapStartTime) / 1000f else 0f
    
    val formatTime = { seconds: Float ->
        val m = (seconds / 60).toInt()
        val s = (seconds % 60).toInt()
        val ms = ((seconds * 100) % 100).toInt()
        "%02d:%02d.%02d".format(m, s, ms)
    }
    
    val formatDuration = { seconds: Long ->
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        "%02d:%02d:%02d".format(h, m, s)
    }

    val maxSpeed = remember(trajectory.size) { (trajectory.maxOfOrNull { it.speed } ?: 10f).let { if (it < 1f) 10f else it } }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val bottomPadding = if (isLandscape) 80.dp else 110.dp

    Box(modifier = Modifier.fillMaxSize().background(BackgroundColor)) {
        if (isMapMode) {
            OsmMapView(
                modifier = Modifier.fillMaxSize(),
                trajectory = trajectory,
                autoFollow = autoFollow,
                isGripMapMode = isGripMapMode,
                knownPois = state.knownPois,
                showPois = state.showPois,
                onUpdatePois = onUpdatePois,
                initialCenter = mapCenter,
                initialZoom = mapZoom,
                onMapStateChange = onMapStateChange,
                onUserInteraction = onUserInteraction
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale *= zoom
                    offsetX += pan.x
                    offsetY += pan.y
                    if (pan.x != 0f || pan.y != 0f) onAutoFollowChange(false)
                }
            }.pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    rotationZ -= dragAmount.x * 0.5f
                    rotationX += dragAmount.y * 0.5f
                    change.consume()
                }
            }) {
                val canvasWidth = size.width
                val canvasHeight = size.height

                val activeCenterX = if (autoFollow && trajectory.isNotEmpty()) trajectory.last().x else bounds.center.x
                val activeCenterY = if (autoFollow && trajectory.isNotEmpty()) trajectory.last().y else bounds.center.y

                val maxRange = max(bounds.width, bounds.height)
                val baseScale = if (maxRange > 0) 800f / maxRange else 1f

                fun project(x: Float, y: Float, z: Float): Offset {
                    val x0 = x - activeCenterX
                    val y0 = y - activeCenterY

                    val radZ = rotationZ * PI / 180f
                    val cz = cos(radZ).toFloat()
                    val sz = sin(radZ).toFloat()
                    val x1 = x0 * cz - y0 * sz
                    val y1 = x0 * sz + y0 * cz

                    val radX = rotationX * PI / 180f
                    val cx = cos(radX).toFloat()
                    val sx = sin(radX).toFloat()
                    val y2 = y1 * cx - z * sx

                    val finalScale = baseScale * scale
                    return Offset(canvasWidth / 2 + x1 * finalScale + offsetX, canvasHeight / 2 - y2 * finalScale + offsetY)
                }

                if (trajectory.size > 1) {
                    for (i in 0 until trajectory.size - 1) {
                        val p1 = trajectory[i]
                        val p2 = trajectory[i + 1]
                        val start = project(p1.x, p1.y, p1.z)
                        val end = project(p2.x, p2.y, p2.z)

                        val color: Color
                        if (isGripMapMode) {
                            val latG = abs(p1.latAccel) / 9.81f
                            val ratio = (latG / 1.0f).coerceIn(0f, 1f)
                             if (ratio < 0.5f) {
                                 val r = (255 * (ratio / 0.5f)).toInt()
                                 color = Color(r, 255, 0)
                             } else {
                                 val g = (255 * (1f - (ratio - 0.5f) / 0.5f)).toInt()
                                 color = Color(255, g, 0)
                             }
                        } else {
                            val ratio = ((p1.speed + p2.speed) / 2 / maxSpeed).coerceIn(0f, 1f)
                            if (ratio < 0.5f) {
                                val g = (255 * (ratio / 0.5f)).toInt()
                                val b = (255 * (1f - ratio / 0.5f)).toInt()
                                color = Color(0, g, b)
                            } else {
                                val r = (255 * ((ratio - 0.5f) / 0.5f)).toInt()
                                val g = (255 * (1f - (ratio - 0.5f) / 0.5f)).toInt()
                                color = Color(r, g, 0)
                            }
                        }

                        drawLine(color = color, start = start, end = end, strokeWidth = 5f * scale.coerceIn(0.5f, 5f), cap = StrokeCap.Round)
                    }
                }
                
                // Draw Stops
                stops.forEach { stop ->
                    val pos = project(stop.x, stop.y, 0f)
                    drawCircle(Color.Red.copy(alpha = 0.5f), 20f * scale.coerceIn(0.5f, 2f), pos)
                    drawCircle(Color.White, 3f, pos)
                }

                if (trajectory.isNotEmpty()) {
                    val last = trajectory.last()
                    val pos = project(last.x, last.y, last.z)
                    val cursorSize = 15f * scale.coerceIn(0.8f, 2f)
                    var angle = 0f
                    if (trajectory.size > 1) {
                        val prev = trajectory[trajectory.size - 2]
                        val dx = last.x - prev.x
                        val dy = last.y - prev.y
                        if (abs(dx) > 0.1 || abs(dy) > 0.1) {
                            val prevPos = project(prev.x, prev.y, prev.z)
                            val screenDx = pos.x - prevPos.x
                            val screenDy = pos.y - prevPos.y
                            angle = atan2(screenDy, screenDx)
                        }
                    }
                    val path = Path().apply {
                        moveTo(pos.x + cos(angle) * cursorSize, pos.y + sin(angle) * cursorSize)
                        lineTo(pos.x + cos(angle + 2.5).toFloat() * cursorSize * 0.8f, pos.y + sin(angle + 2.5).toFloat() * cursorSize * 0.8f)
                        lineTo(pos.x + cos(angle - 2.5).toFloat() * cursorSize * 0.8f, pos.y + sin(angle - 2.5).toFloat() * cursorSize * 0.8f)
                        close()
                    }
                    drawPath(path, Color.White)
                    drawCircle(Color.White, cursorSize * 0.3f, pos)
                }
            }
        }

        // Stats Overlay
        Column(modifier = Modifier.padding(16.dp).align(Alignment.TopStart).background(SurfaceColor.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(12.dp)) {
            Text("Points: ${trajectory.size}", color = TextSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Trip Statistics", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text("Distance: %.2f km".format(tripStats.totalDistanceMeters / 1000f), color = TextSecondary, fontSize = 12.sp)
            Text("Time: ${formatDuration(tripStats.totalMovingTimeSeconds.toLong())}", color = TextSecondary, fontSize = 12.sp)
            val avgSpeed = if (tripStats.totalMovingTimeSeconds > 0) (tripStats.totalDistanceMeters / tripStats.totalMovingTimeSeconds) * 3.6f else 0f
            Text("Avg Speed: %.1f km/h".format(avgSpeed), color = TextSecondary, fontSize = 12.sp)
            Text("Max Speed: %.1f km/h".format(tripStats.maxSpeedMs * 3.6f), color = TextSecondary, fontSize = 12.sp)
            
            if (state.carParameters.hasInternalCombustionEngine) {
                Spacer(modifier = Modifier.height(4.dp))
                Text("Fuel: %.3f L".format(tripStats.totalFuelConsumedLiters), color = WarningColor, fontSize = 12.sp)
                Text("Cost: € %.2f".format(tripStats.totalFuelCostEuros), color = SuccessColor, fontSize = 12.sp)
                
                val avgConsumption = if (tripStats.totalDistanceMeters > 100) (tripStats.totalFuelConsumedLiters / (tripStats.totalDistanceMeters / 1000f)) * 100f else 0f
                Text("Avg Fuel: %.2f L/100km".format(avgConsumption), color = TextSecondary, fontSize = 12.sp)
                val avgCost = if (tripStats.totalDistanceMeters > 100) (tripStats.totalFuelCostEuros / (tripStats.totalDistanceMeters / 1000f)) * 100f else 0f
                Text("Avg Cost: %.2f €/100km".format(avgCost), color = TextSecondary, fontSize = 12.sp)
            } else if (state.carParameters.hasElectricMotor) {
                Spacer(modifier = Modifier.height(4.dp))
                Text("Energy: %.1f kWh".format(tripStats.totalEnergyConsumedKwh), color = WarningColor, fontSize = 12.sp)
                Text("Cost: € %.2f".format(tripStats.totalEnergyCostEuros), color = SuccessColor, fontSize = 12.sp)
                
                val avgConsumption = if (tripStats.totalDistanceMeters > 100) (tripStats.totalEnergyConsumedKwh / (tripStats.totalDistanceMeters / 1000f)) * 100f else 0f
                Text("Avg Energy: %.1f kWh/100km".format(avgConsumption), color = TextSecondary, fontSize = 12.sp)
                val avgCost = if (tripStats.totalDistanceMeters > 100) (tripStats.totalEnergyCostEuros / (tripStats.totalDistanceMeters / 1000f)) * 100f else 0f
                Text("Avg Cost: %.2f €/100km".format(avgCost), color = TextSecondary, fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onResetStats, colors = ButtonDefaults.buttonColors(containerColor = ErrorColor), modifier = Modifier.height(30.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                 Text("Reset Trip", fontSize = 10.sp)
            }
        }
        
        Column(modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = formatTime(elapsedSeconds),
                color = TextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.displaySmall
            )
            if (laps.isNotEmpty()) {
                Text(
                    text = "Last Lap: ${formatTime(laps.last().timeSeconds)}",
                    color = WarningColor,
                    fontSize = 16.sp
                )
            }
        }

        Column(modifier = Modifier.align(Alignment.CenterEnd).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
             FloatingActionButton(
                 onClick = { onAutoFollowChange(!autoFollow) },
                 containerColor = if (autoFollow) SuccessColor else SurfaceColor,
                 contentColor = if (autoFollow) Color.Black else TextSecondary,
                 modifier = Modifier.size(40.dp)
             ) {
                 Icon(Icons.Default.MyLocation, "Follow") // Changed from Home to MyLocation (Target)
             }

             FloatingActionButton(
                 onClick = { onGripMapModeChange(!isGripMapMode) },
                 containerColor = if (isGripMapMode) ErrorColor else AccentColor,
                 contentColor = Color.Black,
                 modifier = Modifier.size(40.dp)
             ) {
                 Text(if (isGripMapMode) "G" else "V", fontWeight = FontWeight.Bold)
             }
             
             // POI Toggle Button
             if (isMapMode) {
                 FloatingActionButton(
                     onClick = onTogglePois,
                     containerColor = if (state.showPois) AccentColor else SurfaceColor,
                     contentColor = if (state.showPois) Color.Black else TextSecondary,
                     modifier = Modifier.size(40.dp)
                 ) {
                     Icon(Icons.Filled.Place, "POIs")
                 }
             }
             
             FloatingActionButton(
                 onClick = { onMapModeChange(!isMapMode) },
                 containerColor = SurfaceColor,
                 contentColor = TextSecondary,
                 modifier = Modifier.size(40.dp)
             ) {
                 Icon(if (isMapMode) Icons.Default.Map else Icons.Default.Map, "Toggle View")
             }
        }

        if (!isMapMode) {
            Row(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding)) {
                Button(onClick = { rotationX = 0f; rotationZ = 0f; scale = 1f; offsetX = 0f; offsetY = 0f }, colors = ButtonDefaults.buttonColors(containerColor = SurfaceColor)) { Text("XY", color = TextPrimary) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { rotationX = 90f; rotationZ = 0f; scale = 1f; offsetX = 0f; offsetY = 0f }, colors = ButtonDefaults.buttonColors(containerColor = SurfaceColor)) { Text("XZ", color = TextPrimary) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { rotationX = 0f; rotationZ = 90f; scale = 1f; offsetX = 0f; offsetY = 0f }, colors = ButtonDefaults.buttonColors(containerColor = SurfaceColor)) { Text("YZ", color = TextPrimary) }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
