package com.omnivault.explorer.tools

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Environment
import com.omnivault.explorer.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class SplitApkBundleInfo(
    val bundleFile: File,
    val apkEntries: List<Pair<String, Long>>,
    val totalApkBytes: Long
)

/**
 * Inspects, extracts, builds, and installs Split-APK bundles (.apks / .xapk / .apkm)
 * using Android's official PackageInstaller session API.
 */
object SplitApkManager {

    fun isSplitBundle(name: String): Boolean {
        val low = name.lowercase()
        return low.endsWith(".apks") || low.endsWith(".xapk") || low.endsWith(".apkm")
    }

    suspend fun inspectBundle(file: File): Result<SplitApkBundleInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = mutableListOf<Pair<String, Long>>()
            ZipFile(file).use { zf ->
                val it = zf.entries()
                while (it.hasMoreElements()) {
                    val e = it.nextElement()
                    if (!e.isDirectory && e.name.lowercase().endsWith(".apk")) {
                        entries.add(e.name to e.size.coerceAtLeast(0L))
                    }
                }
            }
            require(entries.isNotEmpty()) { "No .apk files found inside bundle" }
            SplitApkBundleInfo(file, entries.sortedBy { it.first }, entries.sumOf { it.second })
        }
    }

    /** Extracts a single app (base + splits) into Download/OmniVault_APKs/<pkg>.apks or .apk */
    suspend fun extractInstalledApp(context: Context, packageName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            val baseApk = File(appInfo.sourceDir)
            val splits = appInfo.splitSourceDirs.orEmpty().map { File(it) }.filter { it.exists() }
            val outDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OmniVault_APKs").apply { mkdirs() }
            val label = context.packageManager.getApplicationLabel(appInfo).toString().replace(Regex("[^a-zA-Z0-9._-]+"), "_")

            if (splits.isEmpty()) {
                val outApk = File(outDir, "${label}_$packageName.apk")
                baseApk.copyTo(outApk, overwrite = true)
                outApk
            } else {
                val outBundle = File(outDir, "${label}_$packageName.apks")
                ZipOutputStream(FileOutputStream(outBundle)).use { zos ->
                    (listOf(baseApk) + splits).forEach { apk ->
                        zos.putNextEntry(ZipEntry(apk.name))
                        FileInputStream(apk).use { it.copyTo(zos, 64 * 1024) }
                        zos.closeEntry()
                    }
                }
                outBundle
            }
        }
    }

    /** Streams all .apk entries from a bundle into Android's PackageInstaller session. */
    suspend fun installSplitBundle(context: Context, bundleFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            var count = 0
            try {
                ZipFile(bundleFile).use { zf ->
                    val it = zf.entries()
                    while (it.hasMoreElements()) {
                        val e = it.nextElement()
                        if (e.isDirectory || !e.name.lowercase().endsWith(".apk")) continue
                        val cleanName = e.name.substringAfterLast('/').ifBlank { "split_$count.apk" }
                        zf.getInputStream(e).use { inp ->
                            session.openWrite(cleanName, 0, e.size.coerceAtLeast(-1L)).use { out ->
                                inp.copyTo(out, 64 * 1024)
                                session.fsync(out)
                            }
                        }
                        count++
                    }
                }
                check(count > 0) { "No APK splits inside ${bundleFile.name}" }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else PendingIntent.FLAG_UPDATE_CURRENT
                val intent = Intent(context, MainActivity::class.java).apply {
                    action = "com.omnivault.explorer.INSTALL_COMMIT"
                }
                val pi = PendingIntent.getActivity(context, sessionId, intent, flags)
                session.commit(pi.intentSender)
                "Launched installer session with $count APK split(s)"
            } catch (t: Throwable) {
                runCatching { session.abandon() }
                throw t
            }
        }
    }
}
