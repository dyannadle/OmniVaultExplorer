package com.omnivault.explorer.tools

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class BatteryHealthSnapshot(
    val levelPct: Int,
    val temperatureC: Float,
    val voltageMv: Int,
    val technology: String,
    val healthLabel: String,
    val chargingSource: String
)

data class LiveNetAndMemSnapshot(
    val ramUsedBytes: Long,
    val ramTotalBytes: Long,
    val rxBytesPerSec: Long,
    val txBytesPerSec: Long,
    val appHeapUsedBytes: Long,
    val appHeapMaxBytes: Long
)

data class SensorReading(
    val name: String,
    val valueText: String
)

/**
 * Real Android telemetry reader for RAM, app heap, TrafficStats RX/TX speed,
 * Battery health/voltage/temp, and live hardware sensors.
 */
object SystemMonitorEngine {

    fun readBatteryHealth(context: Context): BatteryHealthSnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val voltMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Unknown"
        val health = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Normal"
        }
        val plug = when (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }
        return BatteryHealthSnapshot(pct, tempC, voltMv, tech, health, plug)
    }

    fun readMemorySnapshot(context: Context): ActivityManager.MemoryInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }

    fun readTotalRxBytes(): Long = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
    fun readTotalTxBytes(): Long = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)

    fun readHeapUsage(): Pair<Long, Long> {
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L) to rt.maxMemory().coerceAtLeast(1L)
    }

    fun listHardwareSensors(context: Context): List<String> {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return emptyList()
        return sm.getSensorList(Sensor.TYPE_ALL).map { "${it.name} (${it.vendor})" }.distinct().sorted()
    }

    fun observeLiveSensors(context: Context): Flow<Map<String, SensorReading>> = callbackFlow {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sm == null) {
            close()
            return@callbackFlow
        }
        val map = linkedMapOf<String, SensorReading>()
        val targets = listOf(
            Sensor.TYPE_ACCELEROMETER to "Accelerometer (m/s²)",
            Sensor.TYPE_LIGHT to "Ambient Light (lux)",
            Sensor.TYPE_PROXIMITY to "Proximity (cm)",
            Sensor.TYPE_PRESSURE to "Barometer (hPa)",
            Sensor.TYPE_GYROSCOPE to "Gyroscope (rad/s)",
            Sensor.TYPE_MAGNETIC_FIELD to "Magnetometer (µT)"
        )
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val label = targets.firstOrNull { it.first == event.sensor.type }?.second ?: return
                val text = when (event.sensor.type) {
                    Sensor.TYPE_LIGHT, Sensor.TYPE_PROXIMITY, Sensor.TYPE_PRESSURE -> "%.1f".format(event.values[0])
                    else -> "x=%.2f  y=%.2f  z=%.2f".format(event.values[0], event.values.getOrElse(1) { 0f }, event.values.getOrElse(2) { 0f })
                }
                map[label] = SensorReading(label, text)
                trySend(map.toMap())
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        targets.forEach { (type, _) ->
            sm.getDefaultSensor(type)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        }
        awaitClose { sm.unregisterListener(listener) }
    }

    fun cpuSummary(): String = "${Runtime.getRuntime().availableProcessors()} cores • ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}"
}
