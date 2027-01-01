package com.omnivault.explorer.core

import android.content.Context
import android.provider.Settings

data class BankingSafetyReport(
    val developerOptionsEnabled: Boolean,
    val usbDebuggingEnabled: Boolean,
    val wifiDebuggingEnabled: Boolean
) {
    val isBankingSafe: Boolean
        get() = !developerOptionsEnabled && !usbDebuggingEnabled && !wifiDebuggingEnabled

    val headline: String
        get() = if (isBankingSafe) {
            "Banking-Safe: Developer Options & Debugging are OFF"
        } else {
            "Notice: Debugging / Developer Mode is ON (NOT needed for OmniVault casting or files!)"
        }
}

/**
 * Checks whether Developer Options, USB Debugging, or Wireless Debugging are enabled.
 * OmniVault casting, live screen mirroring (MediaProjection), file manager, OCR,
 * and cloud drives NEVER require any of these flags — keeping banking/UPI apps safe.
 */
object BankingSafetyChecker {

    fun inspect(context: Context): BankingSafetyReport {
        val cr = context.contentResolver
        val dev = runCatching {
            Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0
        }.getOrDefault(false)
        val usb = runCatching {
            Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) != 0
        }.getOrDefault(false)
        val wifi = runCatching {
            Settings.Global.getInt(cr, "adb_wifi_enabled", 0) != 0
        }.getOrDefault(false)
        return evaluate(dev, usb, wifi)
    }

    /** Pure-Kotlin evaluation helper (JVM-testable). */
    fun evaluate(devEnabled: Boolean, usbEnabled: Boolean, wifiEnabled: Boolean): BankingSafetyReport =
        BankingSafetyReport(
            developerOptionsEnabled = devEnabled,
            usbDebuggingEnabled = usbEnabled,
            wifiDebuggingEnabled = wifiEnabled
        )
}
