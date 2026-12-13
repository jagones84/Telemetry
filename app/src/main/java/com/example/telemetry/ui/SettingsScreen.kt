/*
Copyright © 2025 Giovanni Mauceri. All Rights Reserved.
*/
package com.example.telemetry.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.telemetry.data.CarParameters
import kotlin.math.pow

@Composable
fun SettingsScreenContent(
    currentParams: CarParameters, 
    onSave: (CarParameters) -> Unit, 
    onReset: () -> Unit, 
    onSaveProfile: (String) -> Unit, 
    onLoadProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    profileNames: List<String>
) {
    var showSaveProfileDialog by remember { mutableStateOf(false) }
    var showLoadProfileDialog by remember { mutableStateOf(false) }

    // State holders
    var mass by remember { mutableStateOf(currentParams.massKg.toString()) }
    var driverWeight by remember { mutableStateOf(currentParams.driverWeightKg.toString()) }
    var dragCoeff by remember { mutableStateOf(currentParams.dragCoefficient.toString()) }
    var frontalArea by remember { mutableStateOf(currentParams.frontalAreaM2.toString()) }
    var weightDist by remember { mutableStateOf(currentParams.weightDistributionFront.toString()) }
    var cgHeight by remember { mutableStateOf(currentParams.cgHeightM.toString()) }
    var wheelbase by remember { mutableStateOf(currentParams.wheelbaseM.toString()) }
    var trackWidth by remember { mutableStateOf(currentParams.trackWidthM.toString()) }
    var tireFriction by remember { mutableStateOf(currentParams.tireFrictionCoeff.toString()) }
    var brakeBias by remember { mutableStateOf(currentParams.brakeBiasFront.toString()) }
    var rollSpeedFactor by remember { mutableStateOf(currentParams.rollingResistanceSpeedFactor.toString()) }
    var rollResistCoeff by remember { mutableStateOf(currentParams.rollingResistanceCoeff.toString()) }
    var wheelRadius by remember { mutableStateOf(currentParams.wheelRadiusM.toString()) }
    
    // Suspension
    var suspensionSpringRate by remember { mutableStateOf(currentParams.suspensionSpringRateNperM.toString()) }
    var suspensionDampingRatio by remember { mutableStateOf(currentParams.suspensionDampingRatio.toString()) }
    var suspRollCenter by remember { mutableStateOf(currentParams.suspensionRollCenterHeightM.toString()) }
    
    // Identified Params (ReadOnly for reference or editable)
    var pitchCorr by remember { mutableStateOf(currentParams.pitchAccelCorrectionFactor.toString()) }
    var rollCorr by remember { mutableStateOf(currentParams.rollAccelCorrectionFactor.toString()) }
    var pitchOff by remember { mutableStateOf(currentParams.pitchOffsetDeg.toString()) }
    var rollOff by remember { mutableStateOf(currentParams.rollOffsetDeg.toString()) }
    
    var hasICE by remember { mutableStateOf(currentParams.hasInternalCombustionEngine) }
    var hasElectric by remember { mutableStateOf(currentParams.hasElectricMotor) }

    var maxPower by remember { mutableStateOf(currentParams.maxPowerHp.toString()) }
    var maxTorque by remember { mutableStateOf(currentParams.maxTorqueNm.toString()) }
    var maxSpeed by remember { mutableStateOf(currentParams.maxSpeedKmh.toString()) }
    
    var maxRegen by remember { mutableStateOf(currentParams.maxRegenTorqueNm.toString()) }
    var batteryCap by remember { mutableStateOf(currentParams.batteryCapacityKwh.toString()) }
    var maxBattTorque by remember { mutableStateOf(currentParams.maxBatteryTorqueNm.toString()) }
    var maxBattPower by remember { mutableStateOf(currentParams.maxBatteryPowerHp.toString()) }
    var minCharge by remember { mutableStateOf(currentParams.minBatteryChargeForAssistPercent.toString()) }
    var hysteresis by remember { mutableStateOf(currentParams.batteryRechargeHysteresisPercent.toString()) }
    var engineChargePower by remember { mutableStateOf(currentParams.engineChargingPowerHp.toString()) }

    var fuelPrice by remember { mutableStateOf(currentParams.fuelPriceEurosPerLiter.toString()) }
    var drivetrainEff by remember { mutableStateOf(currentParams.drivetrainEfficiency.toString()) }
    var engineEff by remember { mutableStateOf(currentParams.engineThermalEfficiency.toString()) }
    var accLoad by remember { mutableStateOf(currentParams.accessoriesLoadWatts.toString()) }
    var fuelCalorific by remember { mutableStateOf(currentParams.fuelCalorificValueMJperL.toString()) }
    
    var energyPrice by remember { mutableStateOf(currentParams.energyPriceEurosPerKwh.toString()) }

    var adasDist by remember { mutableStateOf(currentParams.adasWarningDistanceThreshold.toString()) }
    var adasSpeed by remember { mutableStateOf(currentParams.adasWarningSpeedThreshold.toString()) }
    
    var adasWorkloadDist by remember { mutableStateOf(currentParams.adasMaxWorkloadDistance.toString()) }
    var adasAudio by remember { mutableStateOf(currentParams.adasAudioEnabled) }

    LaunchedEffect(currentParams) {
        mass = currentParams.massKg.toString()
        driverWeight = currentParams.driverWeightKg.toString()
        dragCoeff = currentParams.dragCoefficient.toString()
        frontalArea = currentParams.frontalAreaM2.toString()
        weightDist = currentParams.weightDistributionFront.toString()
        cgHeight = currentParams.cgHeightM.toString()
        wheelbase = currentParams.wheelbaseM.toString()
        trackWidth = currentParams.trackWidthM.toString()
        tireFriction = currentParams.tireFrictionCoeff.toString()
        brakeBias = currentParams.brakeBiasFront.toString()
        rollSpeedFactor = currentParams.rollingResistanceSpeedFactor.toString()
        rollResistCoeff = currentParams.rollingResistanceCoeff.toString()
        wheelRadius = currentParams.wheelRadiusM.toString()
        hasICE = currentParams.hasInternalCombustionEngine
        hasElectric = currentParams.hasElectricMotor
        maxPower = currentParams.maxPowerHp.toString()
        maxTorque = currentParams.maxTorqueNm.toString()
        maxSpeed = currentParams.maxSpeedKmh.toString()
        maxRegen = currentParams.maxRegenTorqueNm.toString()
        batteryCap = currentParams.batteryCapacityKwh.toString()
        maxBattTorque = currentParams.maxBatteryTorqueNm.toString()
        maxBattPower = currentParams.maxBatteryPowerHp.toString()
        minCharge = currentParams.minBatteryChargeForAssistPercent.toString()
        hysteresis = currentParams.batteryRechargeHysteresisPercent.toString()
        engineChargePower = currentParams.engineChargingPowerHp.toString()
        fuelPrice = currentParams.fuelPriceEurosPerLiter.toString()
        drivetrainEff = currentParams.drivetrainEfficiency.toString()
        engineEff = currentParams.engineThermalEfficiency.toString()
        accLoad = currentParams.accessoriesLoadWatts.toString()
        fuelCalorific = currentParams.fuelCalorificValueMJperL.toString()
        energyPrice = currentParams.energyPriceEurosPerKwh.toString()
        adasDist = currentParams.adasWarningDistanceThreshold.toString()
        adasSpeed = currentParams.adasWarningSpeedThreshold.toString()
        adasWorkloadDist = currentParams.adasMaxWorkloadDistance.toString()
        adasAudio = currentParams.adasAudioEnabled
        suspensionSpringRate = currentParams.suspensionSpringRateNperM.toString()
        suspensionDampingRatio = currentParams.suspensionDampingRatio.toString()
        suspRollCenter = currentParams.suspensionRollCenterHeightM.toString()
        pitchCorr = currentParams.pitchAccelCorrectionFactor.toString()
        rollCorr = currentParams.rollAccelCorrectionFactor.toString()
        pitchOff = currentParams.pitchOffsetDeg.toString()
        rollOff = currentParams.rollOffsetDeg.toString()
    }

    val getParams = {
        currentParams.copy(
            massKg = mass.toFloatOrNull() ?: currentParams.massKg,
            driverWeightKg = driverWeight.toFloatOrNull() ?: currentParams.driverWeightKg,
            dragCoefficient = dragCoeff.toFloatOrNull() ?: currentParams.dragCoefficient,
            frontalAreaM2 = frontalArea.toFloatOrNull() ?: currentParams.frontalAreaM2,
            weightDistributionFront = weightDist.toFloatOrNull() ?: currentParams.weightDistributionFront,
            cgHeightM = cgHeight.toFloatOrNull() ?: currentParams.cgHeightM,
            wheelbaseM = wheelbase.toFloatOrNull() ?: currentParams.wheelbaseM,
            trackWidthM = trackWidth.toFloatOrNull() ?: currentParams.trackWidthM,
            tireFrictionCoeff = tireFriction.toFloatOrNull() ?: currentParams.tireFrictionCoeff,
            brakeBiasFront = brakeBias.toFloatOrNull() ?: currentParams.brakeBiasFront,
            rollingResistanceSpeedFactor = rollSpeedFactor.toFloatOrNull() ?: currentParams.rollingResistanceSpeedFactor,
            rollingResistanceCoeff = rollResistCoeff.toFloatOrNull() ?: currentParams.rollingResistanceCoeff,
            wheelRadiusM = wheelRadius.toFloatOrNull() ?: currentParams.wheelRadiusM,
            isBrakeBiasDynamic = true,
            hasInternalCombustionEngine = hasICE,
            hasElectricMotor = hasElectric,
            maxTorqueNm = maxTorque.toFloatOrNull() ?: currentParams.maxTorqueNm,
            maxPowerHp = maxPower.toFloatOrNull() ?: currentParams.maxPowerHp,
            maxSpeedKmh = maxSpeed.toFloatOrNull() ?: currentParams.maxSpeedKmh,
            maxRegenTorqueNm = maxRegen.toFloatOrNull() ?: currentParams.maxRegenTorqueNm,
            batteryCapacityKwh = batteryCap.toFloatOrNull() ?: currentParams.batteryCapacityKwh,
            maxBatteryTorqueNm = maxBattTorque.toFloatOrNull() ?: currentParams.maxBatteryTorqueNm,
            maxBatteryPowerHp = maxBattPower.toFloatOrNull() ?: currentParams.maxBatteryPowerHp,
            minBatteryChargeForAssistPercent = minCharge.toFloatOrNull() ?: currentParams.minBatteryChargeForAssistPercent,
            batteryRechargeHysteresisPercent = hysteresis.toFloatOrNull() ?: currentParams.batteryRechargeHysteresisPercent,
            engineChargingPowerHp = engineChargePower.toFloatOrNull() ?: currentParams.engineChargingPowerHp,
            fuelPriceEurosPerLiter = fuelPrice.toFloatOrNull() ?: currentParams.fuelPriceEurosPerLiter,
            drivetrainEfficiency = drivetrainEff.toFloatOrNull() ?: currentParams.drivetrainEfficiency,
            engineThermalEfficiency = engineEff.toFloatOrNull() ?: currentParams.engineThermalEfficiency,
            accessoriesLoadWatts = accLoad.toFloatOrNull() ?: currentParams.accessoriesLoadWatts,
            fuelCalorificValueMJperL = fuelCalorific.toFloatOrNull() ?: currentParams.fuelCalorificValueMJperL,
            energyPriceEurosPerKwh = energyPrice.toFloatOrNull() ?: currentParams.energyPriceEurosPerKwh,
            adasWarningDistanceThreshold = adasDist.toFloatOrNull() ?: currentParams.adasWarningDistanceThreshold,
            adasWarningSpeedThreshold = adasSpeed.toFloatOrNull() ?: currentParams.adasWarningSpeedThreshold,
            adasMaxWorkloadDistance = adasWorkloadDist.toFloatOrNull() ?: currentParams.adasMaxWorkloadDistance,
            adasAudioEnabled = adasAudio,
            suspensionSpringRateNperM = suspensionSpringRate.toFloatOrNull() ?: currentParams.suspensionSpringRateNperM,
            suspensionDampingRatio = suspensionDampingRatio.toFloatOrNull() ?: currentParams.suspensionDampingRatio,
            suspensionRollCenterHeightM = suspRollCenter.toFloatOrNull() ?: currentParams.suspensionRollCenterHeightM,
            pitchAccelCorrectionFactor = pitchCorr.toFloatOrNull() ?: currentParams.pitchAccelCorrectionFactor,
            rollAccelCorrectionFactor = rollCorr.toFloatOrNull() ?: currentParams.rollAccelCorrectionFactor,
            pitchOffsetDeg = pitchOff.toFloatOrNull() ?: currentParams.pitchOffsetDeg,
            rollOffsetDeg = rollOff.toFloatOrNull() ?: currentParams.rollOffsetDeg
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
            Text("Settings", color = TextPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(16.dp))
            
            // Profile Controls
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showLoadProfileDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = PanelColor), modifier = Modifier.weight(1f)) { 
                    Text("Load Profile", color = TextPrimary) 
                }
                Button(onClick = { showSaveProfileDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = AccentColor), modifier = Modifier.weight(1f)) { 
                    Text("Save Profile", color = Color.Black) 
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            // General
            Text("General Configuration", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            SettingsTextField(label = "Car Mass (kg)", value = mass, onValueChange = { mass = it; onSave(getParams()) })
            SettingsTextField(label = "Driver Weight (kg)", value = driverWeight, onValueChange = { driverWeight = it; onSave(getParams()) })
            SettingsTextField(label = "Weight Dist. Front (0-1)", value = weightDist, onValueChange = { weightDist = it; onSave(getParams()) })
            SettingsTextField(label = "Frontal Area (m^2)", value = frontalArea, onValueChange = { frontalArea = it; onSave(getParams()) })
            SettingsTextField(label = "CG Height (m)", value = cgHeight, onValueChange = { cgHeight = it; onSave(getParams()) })
            SettingsTextField(label = "Wheelbase (m)", value = wheelbase, onValueChange = { wheelbase = it; onSave(getParams()) })
            SettingsTextField(label = "Track Width (m)", value = trackWidth, onValueChange = { trackWidth = it; onSave(getParams()) })
            
            // Suspension & Identification
            Text("Suspension & Calibration", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
            SettingsTextField(label = "Spring Rate (N/m)", value = suspensionSpringRate, onValueChange = { suspensionSpringRate = it; onSave(getParams()) })
            SettingsTextField(label = "Damping Ratio (0-1)", value = suspensionDampingRatio, onValueChange = { suspensionDampingRatio = it; onSave(getParams()) })
            SettingsTextField(label = "Roll Center Height (m)", value = suspRollCenter, onValueChange = { suspRollCenter = it; onSave(getParams()) })
            
            Text("Identified Correction Factors (Advanced)", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    SettingsTextField(label = "Pitch Offset", value = pitchOff, onValueChange = { pitchOff = it; onSave(getParams()) })
                    SettingsTextField(label = "Pitch Factor", value = pitchCorr, onValueChange = { pitchCorr = it; onSave(getParams()) })
                }
                Column(Modifier.weight(1f)) {
                    SettingsTextField(label = "Roll Offset", value = rollOff, onValueChange = { rollOff = it; onSave(getParams()) })
                    SettingsTextField(label = "Roll Factor", value = rollCorr, onValueChange = { rollCorr = it; onSave(getParams()) })
                }
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = dragCoeff,
                    onValueChange = { dragCoeff = it; onSave(getParams()) },
                    label = { Text("Drag Coefficient") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = AccentColor,
                        unfocusedBorderColor = TextSecondary,
                        focusedLabelColor = AccentColor,
                        unfocusedLabelColor = TextSecondary,
                        cursorColor = AccentColor
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = {
                    val params = getParams()
                    if (params.maxSpeedKmh > 0 && params.frontalAreaM2 > 0) {
                        val vMax = params.maxSpeedKmh / 3.6f
                        val totalMass = params.massKg + params.driverWeightKg
                        val totalPowerHp = if (hasICE) params.maxPowerHp else if (hasElectric) params.maxBatteryPowerHp else 0f
                        
                        val powerWatts = totalPowerHp * 745.7f
                        val engineForce = powerWatts / vMax
                        val speedFactor = 1 + (params.rollingResistanceSpeedFactor * vMax / 10)
                        val rollingResistanceForce = params.rollingResistanceCoeff * totalMass * 9.81f * speedFactor
                        val aeroForce = engineForce - rollingResistanceForce
                        val rho = 1.225f
                        val cd = aeroForce / (0.5f * rho * params.frontalAreaM2 * vMax.pow(2))
                        if (cd > 0) {
                            dragCoeff = "%.3f".format(cd)
                            onSave(getParams().copy(dragCoefficient = cd))
                        }
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = AccentColor)) {
                    Text("Calc", color = Color.Black)
                }
            }
            
            SettingsTextField(label = "Tire Friction (μ)", value = tireFriction, onValueChange = { tireFriction = it; onSave(getParams()) })
            SettingsTextField(label = "Rolling Resist Coeff", value = rollResistCoeff, onValueChange = { rollResistCoeff = it; onSave(getParams()) })
            SettingsTextField(label = "Rolling Resist Speed Factor", value = rollSpeedFactor, onValueChange = { rollSpeedFactor = it; onSave(getParams()) })
            SettingsTextField(label = "Wheel Radius (m)", value = wheelRadius, onValueChange = { wheelRadius = it; onSave(getParams()) })
            SettingsTextField(label = "Max Speed (km/h)", value = maxSpeed, onValueChange = { maxSpeed = it; onSave(getParams()) })
            SettingsTextField(label = "Brake Bias Front (0-1)", value = brakeBias, onValueChange = { brakeBias = it; onSave(getParams()) })

            Spacer(modifier = Modifier.height(16.dp))
            
            // Powertrain Configuration
            Text("Powertrain", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { hasICE = !hasICE }) {
                Checkbox(checked = hasICE, onCheckedChange = { hasICE = it; onSave(getParams()) }, colors = CheckboxDefaults.colors(checkedColor = AccentColor))
                Text("Internal Combustion Engine", color = TextPrimary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { hasElectric = !hasElectric }) {
                Checkbox(checked = hasElectric, onCheckedChange = { hasElectric = it; onSave(getParams()) }, colors = CheckboxDefaults.colors(checkedColor = AccentColor))
                Text("Electric Motor / Hybrid System", color = TextPrimary)
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            if (hasICE) {
                Text("Engine Parameters", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                SettingsTextField(label = "Max Engine Torque (Nm)", value = maxTorque, onValueChange = { maxTorque = it; onSave(getParams()) })
                SettingsTextField(label = "Max Engine Power (HP)", value = maxPower, onValueChange = { maxPower = it; onSave(getParams()) })
                
                Spacer(modifier = Modifier.height(8.dp))
                Text("Fuel & Efficiency", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                SettingsTextField(label = "Fuel Price (€/L)", value = fuelPrice, onValueChange = { fuelPrice = it; onSave(getParams()) })
                SettingsTextField(label = "Drivetrain Efficiency (0-1)", value = drivetrainEff, onValueChange = { drivetrainEff = it; onSave(getParams()) })
                SettingsTextField(label = "Engine Thermal Efficiency (0-1)", value = engineEff, onValueChange = { engineEff = it; onSave(getParams()) })
                SettingsTextField(label = "Fuel Calorific Value (MJ/L)", value = fuelCalorific, onValueChange = { fuelCalorific = it; onSave(getParams()) })
                SettingsTextField(label = "Accessories Load (Watts)", value = accLoad, onValueChange = { accLoad = it; onSave(getParams()) })
            }
            
            if (hasElectric) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Electric System Parameters", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                SettingsTextField(label = "Battery Capacity (kWh)", value = batteryCap, onValueChange = { batteryCap = it; onSave(getParams()) })
                SettingsTextField(label = "Max Battery Torque (Nm)", value = maxBattTorque, onValueChange = { maxBattTorque = it; onSave(getParams()) })
                SettingsTextField(label = "Max Battery Power (HP)", value = maxBattPower, onValueChange = { maxBattPower = it; onSave(getParams()) })
                SettingsTextField(label = "Max Regen Torque (Nm)", value = maxRegen, onValueChange = { maxRegen = it; onSave(getParams()) })
                SettingsTextField(label = "Energy Price (€/kWh)", value = energyPrice, onValueChange = { energyPrice = it; onSave(getParams()) })
                
                if (hasICE) {
                    // Hybrid specific
                    SettingsTextField(label = "Min Charge for Assist (%)", value = minCharge, onValueChange = { minCharge = it; onSave(getParams()) })
                    SettingsTextField(label = "Recharge Hysteresis (%)", value = hysteresis, onValueChange = { hysteresis = it; onSave(getParams()) })
                    SettingsTextField(label = "Engine Charging Power (HP)", value = engineChargePower, onValueChange = { engineChargePower = it; onSave(getParams()) })
                }
            }
            
            if (hasElectric && !hasICE) {
                    SettingsTextField(label = "Accessories Load (Watts)", value = accLoad, onValueChange = { accLoad = it; onSave(getParams()) })
            }
            if (!hasICE && !hasElectric) {
                    SettingsTextField(label = "Accessories Load (Watts)", value = accLoad, onValueChange = { accLoad = it; onSave(getParams()) })
            }

            Spacer(modifier = Modifier.height(16.dp))
            
            Text("ADAS Settings", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            SettingsTextField(label = "Warning Distance (m)", value = adasDist, onValueChange = { adasDist = it; onSave(getParams()) })
            SettingsTextField(label = "Warning Relative Speed (km/h)", value = adasSpeed, onValueChange = { adasSpeed = it; onSave(getParams()) })
            SettingsTextField(label = "Max Detection Range (m)", value = adasWorkloadDist, onValueChange = { adasWorkloadDist = it; onSave(getParams()) })
            
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { adasAudio = !adasAudio }) {
                Checkbox(checked = adasAudio, onCheckedChange = { adasAudio = it; onSave(getParams()) }, colors = CheckboxDefaults.colors(checkedColor = AccentColor))
                Text("Enable Audio Warnings", color = TextPrimary)
            }

            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onReset, colors = ButtonDefaults.buttonColors(containerColor = ErrorColor), modifier = Modifier.fillMaxWidth()) {
                Text("Reset to Defaults", color = TextPrimary)
            }
            Spacer(modifier = Modifier.height(32.dp))
        }

        if (showSaveProfileDialog) {
            SaveProfileDialog(
                onDismiss = { showSaveProfileDialog = false },
                onSave = { profileName ->
                    onSaveProfile(profileName)
                    showSaveProfileDialog = false
                },
                existingProfiles = profileNames
            )
        }

        if (showLoadProfileDialog) {
            LoadProfileDialog(
                profiles = profileNames,
                onDismiss = { showLoadProfileDialog = false },
                onLoad = { profileName ->
                    onLoadProfile(profileName)
                    showLoadProfileDialog = false
                },
                onDelete = { profileName ->
                    onDeleteProfile(profileName)
                }
            )
        }
    }
}

@Composable
fun SettingsTextField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, 
        onValueChange = onValueChange, 
        label = { Text(label) }, 
        singleLine = true, 
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), 
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = AccentColor,
            unfocusedBorderColor = TextSecondary,
            focusedLabelColor = AccentColor,
            unfocusedLabelColor = TextSecondary,
            cursorColor = AccentColor
        )
    )
}

@Composable
fun SaveProfileDialog(onDismiss: () -> Unit, onSave: (String) -> Unit, existingProfiles: List<String>) {
    var profileName by remember { mutableStateOf("") }
    val isOverwrite by remember { derivedStateOf { existingProfiles.contains(profileName) } }
    Dialog(onDismissRequest = onDismiss) {
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceColor)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Save Profile", color = TextPrimary, style = MaterialTheme.typography.headlineSmall)
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = profileName, 
                    onValueChange = { profileName = it }, 
                    label = { Text("Profile Name") }, 
                    singleLine = true, 
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = AccentColor,
                        unfocusedBorderColor = TextSecondary,
                        focusedLabelColor = AccentColor,
                        unfocusedLabelColor = TextSecondary,
                        cursorColor = AccentColor
                    )
                )
                if (isOverwrite) Text("Profile exists. Saving will overwrite.", color = WarningColor, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) else Text("", modifier = Modifier.height(16.dp)) // Maintain spacing
                if (existingProfiles.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Existing Profiles:", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                    LazyColumn(modifier = Modifier.heightIn(max = 150.dp).fillMaxWidth().padding(vertical = 8.dp)) {
                        items(existingProfiles) { profile ->
                            Row(modifier = Modifier.fillMaxWidth().clickable { profileName = profile }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = (profile == profileName), onClick = { profileName = profile }, colors = RadioButtonDefaults.colors(selectedColor = AccentColor, unselectedColor = TextSecondary))
                                Spacer(Modifier.width(8.dp))
                                Text(profile, color = TextPrimary)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { if (profileName.isNotBlank()) onSave(profileName) }, colors = ButtonDefaults.buttonColors(containerColor = AccentColor)) { Text("Save", color = Color.Black) }
                }
            }
        }
    }
}

@Composable
fun LoadProfileDialog(profiles: List<String>, onDismiss: () -> Unit, onLoad: (String) -> Unit, onDelete: (String) -> Unit) {
    var selectedProfile by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceColor)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Load Profile", color = TextPrimary, style = MaterialTheme.typography.headlineSmall)
                Spacer(modifier = Modifier.height(16.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                    items(profiles) { profile ->
                        Row(Modifier.fillMaxWidth().clickable { selectedProfile = profile }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = (profile == selectedProfile), onClick = { selectedProfile = profile }, colors = RadioButtonDefaults.colors(selectedColor = AccentColor, unselectedColor = TextSecondary))
                            Spacer(Modifier.width(8.dp))
                            Text(profile, color = TextPrimary)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { selectedProfile?.let { onDelete(it); selectedProfile = null } }, enabled = selectedProfile != null, colors = ButtonDefaults.buttonColors(containerColor = ErrorColor)) { Text("Delete") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { selectedProfile?.let { onLoad(it) } }, enabled = selectedProfile != null, colors = ButtonDefaults.buttonColors(containerColor = AccentColor)) { Text("Load", color = Color.Black) }
                }
            }
        }
    }
}
