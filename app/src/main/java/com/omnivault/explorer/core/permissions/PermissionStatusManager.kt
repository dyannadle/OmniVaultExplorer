package com.omnivault.explorer.core.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class PermissionState {
    GRANTED,
    DENIED,
    OPTIONAL_UNAVAILABLE,
    SPECIAL_SETTING_REQUIRED
}

data class PermissionStatusItem(
    val id: String,
    val title: String,
    val state: PermissionState,
    val whyNeeded: String,
    val fallbackIfDeclined: String,
    val requiredForCoreOffline: Boolean = false
)

/**
 * Reports real Android runtime/special permission states honestly without ever
 * assuming or faking access.
 */
@Singleton
class PermissionStatusManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun getAllStatuses(): List<PermissionStatusItem> {
        val items = mutableListOf<PermissionStatusItem>()

        // 1. All Files Access (Android 11+) / Legacy Storage (Android 8-10)
        val allFilesGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            hasRuntimePermission(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        items.add(
            PermissionStatusItem(
                id = "all_files",
                title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All Files Access" else "Shared Storage Access",
                state = if (allFilesGranted) PermissionState.GRANTED else PermissionState.SPECIAL_SETTING_REQUIRED,
                whyNeeded = "Lets you browse, search, organize, and analyze accessible shared storage folders, archives, and hidden dotfiles offline.",
                fallbackIfDeclined = "You can still use SAF (user-selected folders), app-specific storage, media tools, and network features.",
                requiredForCoreOffline = false
            )
        )

        // 2. Media Permissions (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val mediaGranted = hasRuntimePermission(Manifest.permission.READ_MEDIA_IMAGES) &&
                hasRuntimePermission(Manifest.permission.READ_MEDIA_VIDEO) &&
                hasRuntimePermission(Manifest.permission.READ_MEDIA_AUDIO)
            items.add(
                PermissionStatusItem(
                    id = "media",
                    title = "Photos, Videos & Audio",
                    state = if (mediaGranted) PermissionState.GRANTED else PermissionState.DENIED,
                    whyNeeded = "Shows accurate category counts, recent media, and thumbnails on the Home dashboard.",
                    fallbackIfDeclined = "Core browsing works via All Files Access or manual SAF folder selection."
                )
            )
        }

        // 3. Notifications (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            items.add(
                PermissionStatusItem(
                    id = "notifications",
                    title = "Notifications",
                    state = if (hasRuntimePermission(Manifest.permission.POST_NOTIFICATIONS)) {
                        PermissionState.GRANTED
                    } else PermissionState.DENIED,
                    whyNeeded = "Displays live foreground status for the TV sharing server, backups, and long-running file transfers.",
                    fallbackIfDeclined = "Transfers and servers still run while open, with status shown inside the app."
                )
            )
        }

        // 4. Nearby Wi-Fi Devices (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            items.add(
                PermissionStatusItem(
                    id = "nearby_wifi",
                    title = "Nearby Wi-Fi Devices",
                    state = if (hasRuntimePermission(Manifest.permission.NEARBY_WIFI_DEVICES)) {
                        PermissionState.GRANTED
                    } else PermissionState.DENIED,
                    whyNeeded = "Helps discover local TVs, LocalSend peers, and mDNS/NSD services on your Wi-Fi without needing location access.",
                    fallbackIfDeclined = "You can still enter a device IP address manually or use the TV Link (/d) URL."
                )
            )
        }

        // 5. Install Unknown Apps (optional, only for APK handoff)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canInstall = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            items.add(
                PermissionStatusItem(
                    id = "install_apk",
                    title = "Install APKs (Optional)",
                    state = if (canInstall) PermissionState.GRANTED else PermissionState.SPECIAL_SETTING_REQUIRED,
                    whyNeeded = "Allows handing off an APK file you tap directly to Android's system package installer.",
                    fallbackIfDeclined = "All browsing, APK inspection, and exporting features keep working normally."
                )
            )
        }

        return items
    }

    fun hasRuntimePermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        /** Pure helper for unit tests to classify access capabilities without Android context. */
        fun summarizeAccessMode(allFilesGranted: Boolean, hasShizuku: Boolean, hasRoot: Boolean): String = when {
            allFilesGranted && hasRoot -> "Full Storage + Root"
            allFilesGranted && hasShizuku -> "Full Storage + Shizuku"
            allFilesGranted -> "Shared Storage Ready"
            else -> "Limited (SAF / App Storage)"
        }
    }
}
