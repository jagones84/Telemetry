/*
Copyright © 2024 Giovanni Mauceri. All Rights Reserved. Unauthorized copying, modification, distribution, or public performance of this software is strictly prohibited.
*/
package com.example.telemetry.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class CarParametersRepository(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("car_params_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        private const val CURRENT_PARAMS_KEY = "current_car_parameters"
        private const val PROFILE_NAMES_KEY = "profile_names"
        private const val TRIP_STATS_KEY = "trip_stats"
        private const val TRAJECTORY_KEY = "trajectory_data"
        private const val CALIBRATION_KEY = "sensor_calibration_matrix"
        private const val BATTERY_CHARGE_KEY = "last_battery_charge_percent"
        private fun getProfileKey(profileName: String) = "profile_$profileName"
    }

    fun saveCurrentParameters(params: CarParameters) {
        val json = gson.toJson(params)
        prefs.edit().putString(CURRENT_PARAMS_KEY, json).apply()
    }

    fun loadCurrentParameters(): CarParameters {
        val json = prefs.getString(CURRENT_PARAMS_KEY, null)
        return if (json != null) {
            gson.fromJson(json, CarParameters::class.java)
        } else {
            CarParameters() // Return default if nothing is saved
        }
    }

    fun getProfileNames(): List<String> {
        val json = prefs.getString(PROFILE_NAMES_KEY, null)
        return if (json != null) {
            val type = object : TypeToken<List<String>>() {}.type
            gson.fromJson<List<String>>(json, type).sorted()
        } else {
            emptyList()
        }
    }

    fun saveProfile(profileName: String, params: CarParameters) {
        val profileKey = getProfileKey(profileName)
        val jsonParams = gson.toJson(params)
        prefs.edit().putString(profileKey, jsonParams).apply()

        val currentProfiles = getProfileNames().toMutableSet()
        currentProfiles.add(profileName)
        val jsonProfiles = gson.toJson(currentProfiles.toList())
        prefs.edit().putString(PROFILE_NAMES_KEY, jsonProfiles).apply()
    }

    fun loadProfile(profileName: String): CarParameters? {
        val profileKey = getProfileKey(profileName)
        val json = prefs.getString(profileKey, null)
        return if (json != null) {
            gson.fromJson(json, CarParameters::class.java)
        } else {
            null
        }
    }

    fun deleteProfile(profileName: String) {
        val profileKey = getProfileKey(profileName)
        prefs.edit().remove(profileKey).apply()

        val currentProfiles = getProfileNames().toMutableSet()
        if (currentProfiles.remove(profileName)) {
            val jsonProfiles = gson.toJson(currentProfiles.toList())
            prefs.edit().putString(PROFILE_NAMES_KEY, jsonProfiles).apply()
        }
    }

    fun saveTripStats(stats: TripStats) {
        val json = gson.toJson(stats)
        prefs.edit().putString(TRIP_STATS_KEY, json).apply()
    }

    fun loadTripStats(): TripStats {
        val json = prefs.getString(TRIP_STATS_KEY, null)
        return if (json != null) {
            gson.fromJson(json, TripStats::class.java)
        } else {
            TripStats()
        }
    }
    
    fun clearTripStats() {
        prefs.edit().remove(TRIP_STATS_KEY).apply()
        prefs.edit().remove(TRAJECTORY_KEY).apply()
    }

    fun saveTrajectory(trajectory: List<TrajectoryPoint>) {
        val json = gson.toJson(trajectory)
        prefs.edit().putString(TRAJECTORY_KEY, json).apply()
    }

    fun loadTrajectory(): List<TrajectoryPoint> {
        val json = prefs.getString(TRAJECTORY_KEY, null)
        return if (json != null) {
            val type = object : TypeToken<List<TrajectoryPoint>>() {}.type
            gson.fromJson(json, type)
        } else {
            emptyList()
        }
    }
    
    fun saveCalibration(matrix: List<Float>) {
        val json = gson.toJson(matrix)
        prefs.edit().putString(CALIBRATION_KEY, json).apply()
    }
    
    fun loadCalibration(): List<Float> {
        val json = prefs.getString(CALIBRATION_KEY, null)
        return if (json != null) {
            val type = object : TypeToken<List<Float>>() {}.type
            gson.fromJson(json, type)
        } else {
            // Identity matrix default
            listOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        }
    }

    fun saveBatteryCharge(chargePercent: Float) {
        prefs.edit().putFloat(BATTERY_CHARGE_KEY, chargePercent).apply()
    }

    fun loadBatteryCharge(): Float {
        // Default to 50% if not found
        return prefs.getFloat(BATTERY_CHARGE_KEY, 50f)
    }
}
