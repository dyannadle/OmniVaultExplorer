package com.omnivault.explorer.tools

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Environment
import com.omnivault.explorer.OmniVaultApp
import com.omnivault.explorer.core.AppInfoEntry
import com.omnivault.explorer.core.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class PrivilegeMode(val label: String) {
    ROOT("ROOT (su)"),
    SHIZUKU("SHIZUKU (ADB)"),
    STANDARD("STANDARD")
}

enum class UninstallMode {
    USER_0,
    USER_0_KEEP_DATA,
    FULL_OR_UPDATES,
    ROOT_HARD_REMOVE
}

data class ShellResult(
    val exitCode: Int,
    val output: String,
    val usedMode: PrivilegeMode
) {
    val success: Boolean get() = exitCode == 0
}

data class ApkFileInfo(
    val apkFile: File,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val targetSdk: Int,
    val permissions: List<String>,
    val isAlreadyInstalled: Boolean,
    val installedIsSystem: Boolean
)

object ApkManager {

    private val criticalPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.settings",
        "com.android.providers.telephony",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.shell",
        "com.android.keychain",
        "com.android.inputdevices"
    )

    fun detectPrivilegeMode(): PrivilegeMode {
        val app = OmniVaultApp.instance
        return when {
            app.storageRepository.isRootAvailable() -> PrivilegeMode.ROOT
            app.shizukuBridge.isConnected() -> PrivilegeMode.SHIZUKU
            else -> PrivilegeMode.STANDARD
        }
    }

    fun isRootAvailable(): Boolean = OmniVaultApp.instance.storageRepository.isRootAvailable()

    fun isShizukuConnected(): Boolean = OmniVaultApp.instance.shizukuBridge.isConnected()

    suspend fun listInstalledApps(
        context: Context,
        includeSystem: Boolean = true,
        includeUninstalled: Boolean = true
    ): List<AppInfoEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.MATCH_DISABLED_COMPONENTS or
            (if (includeUninstalled) PackageManager.MATCH_UNINSTALLED_PACKAGES else 0)

        val packages = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
        } catch (_: Throwable) {
            emptyList()
        }

        packages.mapNotNull { pi ->
            val ai = pi.applicationInfo ?: return@mapNotNull null
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSys && !includeSystem) return@mapNotNull null
            val isUpdatedSys = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val isInstalled = (ai.flags and ApplicationInfo.FLAG_INSTALLED) != 0
            val apkPath = ai.sourceDir.orEmpty()
            val apkFile = if (apkPath.isNotEmpty()) File(apkPath) else null
            val splitPaths = ai.splitSourceDirs?.toList().orEmpty()
            var totalSize = if (apkFile?.exists() == true) apkFile.length() else 0L
            for (sp in splitPaths) {
                val sf = File(sp)
                if (sf.exists()) totalSize += sf.length()
            }
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pi.packageName)
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
            val perms = pi.requestedPermissions?.toList().orEmpty()

            AppInfoEntry(
                appName = label,
                packageName = pi.packageName,
                versionName = pi.versionName ?: "—",
                versionCode = vCode,
                apkPath = apkPath,
                splitApkPaths = splitPaths,
                dataDir = ai.dataDir.orEmpty(),
                apkSize = totalSize,
                isSystemApp = isSys,
                isUpdatedSystemApp = isUpdatedSys,
                isEnabled = ai.enabled,
                isInstalledForUser = isInstalled,
                targetSdk = ai.targetSdkVersion,
                minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai.minSdkVersion else 0,
                uid = ai.uid,
                permissionsCount = perms.size,
                permissions = perms,
                partitionTag = computePartitionTag(apkPath, isSys, isUpdatedSys),
                lastUpdateTime = pi.lastUpdateTime,
                isCriticalSystem = pi.packageName in criticalPackages
            )
        }.sortedBy { it.appName.lowercase() }
    }

    private fun computePartitionTag(path: String, isSystem: Boolean, isUpdated: Boolean): String = when {
        isUpdated -> "SYS+UPD"
        path.startsWith("/system/priv-app") -> "PRIV-APP"
        path.startsWith("/system/app") -> "SYSTEM"
        path.startsWith("/product/") -> "PRODUCT"
        path.startsWith("/vendor/") -> "VENDOR"
        path.startsWith("/system_ext/") -> "SYS_EXT"
        path.startsWith("/odm/") -> "ODM"
        path.startsWith("/apex/") -> "APEX"
        isSystem -> "SYSTEM"
        else -> "USER"
    }

    fun loadAppIcon(context: Context, packageName: String): Drawable? {
        return try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun inspectApkFile(context: Context, apkFile: File): ApkFileInfo? = withContext(Dispatchers.IO) {
        return@withContext try {
            val pm = context.packageManager
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_PERMISSIONS)
            } ?: return@withContext null

            val ai = pi.applicationInfo
            if (ai != null) {
                ai.sourceDir = apkFile.absolutePath
                ai.publicSourceDir = apkFile.absolutePath
            }
            val label = if (ai != null) {
                runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(apkFile.nameWithoutExtension)
            } else apkFile.nameWithoutExtension

            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }

            val installedInfo = runCatching { pm.getApplicationInfo(pi.packageName, 0) }.getOrNull()
            ApkFileInfo(
                apkFile = apkFile,
                appName = label,
                packageName = pi.packageName,
                versionName = pi.versionName ?: "—",
                versionCode = vCode,
                targetSdk = ai?.targetSdkVersion ?: 0,
                permissions = pi.requestedPermissions?.toList().orEmpty(),
                isAlreadyInstalled = installedInfo != null,
                installedIsSystem = installedInfo != null && (installedInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            )
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun extractApk(entry: AppInfoEntry, subdir: String = "OmniVault_APKs"): File? =
        withContext(Dispatchers.IO) {
            return@withContext try {
                val src = File(entry.apkPath)
                if (!src.exists()) return@withContext null
                val outDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    subdir
                ).apply { mkdirs() }
                val safeName = entry.appName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val dst = File(outDir, "${safeName}_v${entry.versionName}.apk")
                src.copyTo(dst, overwrite = true)

                // Also back up split APKs if present
                if (entry.splitApkPaths.isNotEmpty()) {
                    val splitDir = File(outDir, "${safeName}_splits").apply { mkdirs() }
                    entry.splitApkPaths.forEach { sp ->
                        val sf = File(sp)
                        if (sf.exists()) runCatching { sf.copyTo(File(splitDir, sf.name), overwrite = true) }
                    }
                }
                dst
            } catch (_: Throwable) {
                null
            }
        }

    /** Executes an app uninstall using Root (su), Shizuku (ADB), or falls back cleanly. */
    suspend fun uninstallApp(
        context: Context,
        entry: AppInfoEntry,
        mode: UninstallMode,
        backupFirst: Boolean = true
    ): ShellResult = withContext(Dispatchers.IO) {
        if (backupFirst && entry.apkPath.isNotEmpty()) {
            extractApk(entry, subdir = "OmniVault_APKs/Backups")
        }

        val priv = detectPrivilegeMode()
        if (priv == PrivilegeMode.STANDARD) {
            withContext(Dispatchers.Main) {
                FileUtils.launchUninstallIntent(context, entry.packageName)
            }
            return@withContext ShellResult(
                0,
                if (entry.isSystemApp) {
                    "Opened system dialog. To uninstall system/root APKs directly, enable Shizuku (no root) or Root (su)."
                } else {
                    "Opened Android uninstall confirmation dialog."
                },
                PrivilegeMode.STANDARD
            )
        }

        val pkg = escapeShell(entry.packageName)
        return@withContext when (mode) {
            UninstallMode.USER_0 -> runPrivileged("pm uninstall --user 0 '$pkg'")
            UninstallMode.USER_0_KEEP_DATA -> runPrivileged("pm uninstall -k --user 0 '$pkg'")
            UninstallMode.FULL_OR_UPDATES -> runPrivileged("pm uninstall '$pkg'")
            UninstallMode.ROOT_HARD_REMOVE -> hardRemoveSystemApk(entry)
        }
    }

    /** Hard removes a system APK directory using root (su) with mount-rw attempt + pm uninstall. */
    private suspend fun hardRemoveSystemApk(entry: AppInfoEntry): ShellResult = withContext(Dispatchers.IO) {
        if (!isRootAvailable()) {
            return@withContext if (isShizukuConnected()) {
                val res = runPrivileged("pm uninstall --user 0 '${escapeShell(entry.packageName)}'", preferRoot = false)
                ShellResult(
                    res.exitCode,
                    "No root (su) detected — removed via Shizuku for user 0 instead:\n${res.output}",
                    PrivilegeMode.SHIZUKU
                )
            } else {
                ShellResult(-1, "Root (su) is required for physical APK deletion from /system.", PrivilegeMode.STANDARD)
            }
        }

        val apkPath = entry.apkPath
        val apkParent = File(apkPath).parentFile?.absolutePath ?: ""
        val mountPoint = when {
            apkPath.startsWith("/system_ext") -> "/system_ext"
            apkPath.startsWith("/product") -> "/product"
            apkPath.startsWith("/vendor") -> "/vendor"
            apkPath.startsWith("/odm") -> "/odm"
            apkPath.startsWith("/system") -> "/system"
            else -> "/"
        }
        val pkg = escapeShell(entry.packageName)
        val safeTarget = if (
            apkParent.startsWith("/system/app/") ||
            apkParent.startsWith("/system/priv-app/") ||
            apkParent.startsWith("/product/app/") ||
            apkParent.startsWith("/product/priv-app/") ||
            apkParent.startsWith("/vendor/app/") ||
            apkParent.startsWith("/vendor/priv-app/") ||
            apkParent.startsWith("/system_ext/app/") ||
            apkParent.startsWith("/system_ext/priv-app/") ||
            apkParent.startsWith("/odm/app/") ||
            apkParent.startsWith("/odm/priv-app/")
        ) apkParent else apkPath

        val script = buildString {
            append("am force-stop '$pkg' 2>/dev/null; ")
            append("pm uninstall --user 0 '$pkg' 2>&1; ")
            append("mount -o rw,remount '$mountPoint' 2>/dev/null || mount -o rw,remount / 2>/dev/null; ")
            if (safeTarget.isNotBlank() && safeTarget != "/" && safeTarget != "/system" && safeTarget != "/product" && safeTarget != "/vendor") {
                append("rm -rf '${escapeShell(safeTarget)}' 2>&1; ")
                append("if [ -e '${escapeShell(safeTarget)}' ]; then echo 'NOTE: Partition is read-only (dm-verity/EROFS), but package was uninstalled for user 0!'; else echo 'HARD_REMOVED_OK'; fi")
            }
        }
        val res = runShellCommand(script, preferRoot = true)
        val ok = res.output.contains("Success", ignoreCase = true) || res.output.contains("HARD_REMOVED_OK")
        ShellResult(if (ok) 0 else res.exitCode, res.output.trim().ifBlank { "Completed" }, PrivilegeMode.ROOT)
    }

    suspend fun restoreApp(packageName: String): ShellResult =
        runPrivileged("cmd package install-existing '${escapeShell(packageName)}'")

    suspend fun setAppEnabled(packageName: String, enabled: Boolean): ShellResult {
        val pkg = escapeShell(packageName)
        return if (enabled) runPrivileged("pm enable '$pkg'")
        else runPrivileged("pm disable-user --user 0 '$pkg'")
    }

    suspend fun forceStop(packageName: String): ShellResult =
        runPrivileged("am force-stop '${escapeShell(packageName)}'")

    suspend fun clearAppData(packageName: String): ShellResult =
        runPrivileged("pm clear '${escapeShell(packageName)}'")

    suspend fun installApkSilently(apkFile: File): ShellResult =
        runPrivileged("pm install -r -d '${escapeShell(apkFile.absolutePath)}'")

    suspend fun runPrivileged(command: String, preferRoot: Boolean = true): ShellResult {
        return runShellCommand(command, preferRoot = preferRoot)
    }

    suspend fun runShellCommand(command: String, preferRoot: Boolean = true): ShellResult =
        withContext(Dispatchers.IO) {
            val hasRoot = isRootAvailable()
            val hasShizuku = isShizukuConnected()
            if (preferRoot && hasRoot) {
                return@withContext execDirect("su", listOf("-c", command), PrivilegeMode.ROOT)
            }
            if (hasShizuku) {
                val (code, out) = OmniVaultApp.instance.shizukuBridge.execCommand(command)
                return@withContext ShellResult(code, out.trim(), PrivilegeMode.SHIZUKU)
            }
            if (hasRoot) {
                return@withContext execDirect("su", listOf("-c", command), PrivilegeMode.ROOT)
            }
            execDirect("sh", listOf("-c", command), PrivilegeMode.STANDARD)
        }

    private fun execDirect(binary: String, args: List<String>, mode: PrivilegeMode): ShellResult {
        return try {
            val cmd = listOf(binary) + args
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            val trimmed = if (out.length > 64_000) out.take(64_000) + "\n...(truncated)" else out
            ShellResult(code, trimmed.trim(), mode)
        } catch (t: Throwable) {
            ShellResult(-1, t.message ?: "Command failed", mode)
        }
    }

    suspend fun exportAppsListCsv(apps: List<AppInfoEntry>): File? = withContext(Dispatchers.IO) {
        return@withContext try {
            val outDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "OmniVault_APKs"
            ).apply { mkdirs() }
            val dst = File(outDir, "installed_apps_${System.currentTimeMillis() / 1000}.csv")
            val sb = StringBuilder("App Name,Package Name,Version,Partition,Size Bytes,Enabled,Installed,APK Path\n")
            apps.forEach { a ->
                val cleanName = a.appName.replace("\"", "\"\"")
                val cleanPath = a.apkPath.replace("\"", "\"\"")
                sb.append("\"$cleanName\",\"${a.packageName}\",\"${a.versionName}\",\"${a.partitionTag}\",${a.apkSize},${a.isEnabled},${a.isInstalledForUser},\"$cleanPath\"\n")
            }
            dst.writeText(sb.toString())
            dst
        } catch (_: Throwable) {
            null
        }
    }

    private fun escapeShell(s: String): String = s.replace("'", "'\\''")
}
