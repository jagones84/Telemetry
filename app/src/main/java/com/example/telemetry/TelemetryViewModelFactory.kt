/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.telemetry.data.CarParametersRepository
import com.example.telemetry.data.SensorSystem

class TelemetryViewModelFactory(
    private val context: Context,
    private val sensorSystem: SensorSystem,
    private val carParametersRepository: CarParametersRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TelemetryViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return TelemetryViewModel(context, sensorSystem, carParametersRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
