package com.omnivault.explorer.network

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocalHotspotInfo(
    val active: Boolean = false,
    val ssid: String = "",
    val passphrase: String = "",
    val status: String = "Stopped"
) {
    fun wifiQrPayload(): String {
        if (!active || ssid.isBlank()) return ""
        fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
        return "WIFI:T:WPA;S:${esc(ssid)};P:${esc(passphrase)};;"
    }
}

/**
 * Router-free peer-to-peer hotspot helper using Android's LocalOnlyHotspot API (API 26+).
 * Generates an instant private Wi-Fi SSID + passphrase + camera-scannable QR code
 * so phones/laptops/TVs can share files directly without any router or AP isolation!
 */
object HotspotP2pHelper {
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private val _state = MutableStateFlow(LocalHotspotInfo())
    val state: StateFlow<LocalHotspotInfo> = _state.asStateFlow()

    @Suppress("MissingPermission")
    fun start(context: Context) {
        if (reservation != null) return
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wm == null) {
            _state.value = LocalHotspotInfo(status = "Wi-Fi hardware unavailable")
            return
        }
        _state.value = LocalHotspotInfo(status = "Starting private hotspot...")
        try {
            wm.startLocalOnlyHotspot(
                object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                        reservation = res
                        val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            res.softApConfiguration.ssid.orEmpty()
                        } else {
                            @Suppress("DEPRECATION")
                            res.wifiConfiguration?.SSID.orEmpty().trim('"')
                        }
                        val pass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            res.softApConfiguration.passphrase.orEmpty()
                        } else {
                            @Suppress("DEPRECATION")
                            res.wifiConfiguration?.preSharedKey.orEmpty().trim('"')
                        }
                        _state.value = LocalHotspotInfo(true, ssid, pass, "Active — scan QR to join!")
                    }

                    override fun onStopped() {
                        reservation = null
                        _state.value = LocalHotspotInfo(status = "Hotspot stopped")
                    }

                    override fun onFailed(reason: Int) {
                        reservation = null
                        val msg = when (reason) {
                            ERROR_NO_CHANNEL -> "No Wi-Fi channel available"
                            ERROR_GENERIC -> "Hotspot failed (disable normal hotspot or grant Nearby Wi-Fi / Location)"
                            ERROR_INCOMPATIBLE_MODE -> "Turn off conflicting Wi-Fi Direct/Hotspot mode first"
                            ERROR_TETHERING_DISALLOWED -> "Hotspot disallowed by system policy"
                            else -> "Hotspot failed (code $reason)"
                        }
                        _state.value = LocalHotspotInfo(status = msg)
                    }
                },
                Handler(Looper.getMainLooper())
            )
        } catch (t: Throwable) {
            _state.value = LocalHotspotInfo(status = "Permission needed: ${t.message ?: "Nearby Wi-Fi / Location"}")
        }
    }

    fun stop() {
        runCatching { reservation?.close() }
        reservation = null
        _state.value = LocalHotspotInfo(status = "Stopped")
    }
}
