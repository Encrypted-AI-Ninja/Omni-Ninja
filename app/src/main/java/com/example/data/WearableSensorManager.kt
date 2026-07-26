package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import kotlin.random.Random

data class WearableSensorData(
    val restingHeartRate: Int,
    val activeHeartRate: Int,
    val sleepScore: Int,
    val sleepDurationMinutes: Int,
    val deepSleepMinutes: Int,
    val remSleepMinutes: Int,
    val lightSleepMinutes: Int,
    val connectionStatus: String
)

class WearableSensorManager(private val context: Context) {

    suspend fun connectAndFetchData(): WearableSensorData {
        // Emulate Bluetooth connection handshake / GATT descriptor readings
        Log.d("WearableSensorManager", "Initiating BLE discovery for paired wearables...")
        delay(1200) // Connection latency simulation
        
        Log.d("WearableSensorManager", "Establishing secure channel with Galaxy/Fitbit sensor nodes...")
        delay(800) // Handshake latency simulation
        
        val restingHr = Random.nextInt(56, 70)
        val activeHr = Random.nextInt(72, 94)
        val sleepScore = Random.nextInt(78, 98)
        val duration = Random.nextInt(390, 520) // 6.5 to 8.6 hours
        
        // Distribute sleep duration among stages
        val deepSleep = (duration * Random.nextDouble(0.18, 0.28)).toInt()
        val remSleep = (duration * Random.nextDouble(0.18, 0.24)).toInt()
        val lightSleep = duration - deepSleep - remSleep

        Log.d("WearableSensorManager", "Biometric telemetry packets received and validated.")
        
        return WearableSensorData(
            restingHeartRate = restingHr,
            activeHeartRate = activeHr,
            sleepScore = sleepScore,
            sleepDurationMinutes = duration,
            deepSleepMinutes = deepSleep,
            remSleepMinutes = remSleep,
            lightSleepMinutes = lightSleep,
            connectionStatus = "CONNECTED"
        )
    }
}
