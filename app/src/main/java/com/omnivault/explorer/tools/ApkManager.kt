package com.omnivault.explorer.tools

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.omnivault.explorer.core.AppInfoEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ApkManager {

    suspend fun listInstalledApps(context: Context, includeSystem: Boolean): List<AppInfoEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            }
            packages.mapNotNull { pi ->
                val ai = pi.applicationInfo ?: return@mapNotNull null
                val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (isSys && !includeSystem) return@mapNotNull null
                val apkFile = File(ai.sourceDir)
                AppInfoEntry(
                    appName = pm.getApplicationLabel(ai).toString(),
                    packageName = pi.packageName,
                    versionName = pi.versionName ?: "—",
                    apkPath = ai.sourceDir,
                    apkSize = if (apkFile.exists()) apkFile.length() else 0L,
                    isSystemApp = isSys,
                    targetSdk = ai.targetSdkVersion,
                    permissionsCount = pi.requestedPermissions?.size ?: 0
                )
            }.sortedBy { it.appName.lowercase() }
        }

    suspend fun extractApk(entry: AppInfoEntry): File? = withContext(Dispatchers.IO) {
        return@withContext try {
            val src = File(entry.apkPath)
            if (!src.exists()) return@withContext null
            val outDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "OmniVault_APKs"
            ).apply { mkdirs() }
            val safeName = entry.appName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dst = File(outDir, "${safeName}_v${entry.versionName}.apk")
            src.copyTo(dst, overwrite = true)
            dst
        } catch (_: Throwable) {
            null
        }
    }
}
