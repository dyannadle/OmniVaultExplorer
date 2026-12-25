package com.omnivault.explorer.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FileUtils {

    private val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        val exp = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(1, units.size)
        val value = bytes / 1024.0.pow(exp.toDouble())
        return String.format(Locale.getDefault(), "%.2f %s", value, units[exp - 1])
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "—"
        return dateFormat.format(Date(millis))
    }

    fun getExtension(name: String): String {
        val idx = name.lastIndexOf('.')
        return if (idx in 1 until name.length - 1) name.substring(idx + 1).lowercase(Locale.ROOT) else ""
    }

    fun getMimeType(name: String): String {
        val ext = getExtension(name)
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            "json" -> "application/json"
            "txt", "log", "md", "xml", "kt", "java", "py", "js", "html", "css", "csv", "ini", "conf", "prop", "sh" -> "text/plain"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    fun isImage(name: String) = getExtension(name) in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")
    fun isVideo(name: String) = getExtension(name) in setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts")
    fun isAudio(name: String) = getExtension(name) in setOf("mp3", "m4a", "wav", "flac", "ogg", "aac", "opus")
    fun isApk(name: String) = getExtension(name) == "apk"
    fun isPdf(name: String) = getExtension(name) == "pdf"
    fun isArchive(name: String) = getExtension(name) in setOf("zip", "jar", "tar", "gz", "7z", "rar", "bz2", "xz")
    fun isDoc(name: String) = getExtension(name) in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml", "rtf", "epub")
    fun isTextLike(name: String): Boolean {
        val ext = getExtension(name)
        return ext in setOf(
            "txt", "log", "md", "json", "xml", "html", "htm", "css", "js", "ts",
            "kt", "java", "py", "c", "cpp", "h", "sh", "yaml", "yml", "ini", "conf",
            "properties", "prop", "gradle", "csv", "svg", "sql", "nomedia"
        ) || name.startsWith(".")
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun openAllFilesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Throwable) {
                val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    fun openDeveloperOptions(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Throwable) {
                Toast.makeText(context, "Open Settings -> Developer options", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openShizukuApp(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
        } else {
            val market = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(market)
            } catch (_: Throwable) {
                Toast.makeText(context, "Install Shizuku from Play Store or GitHub", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun openSystemDocumentsUi(context: Context) {
        val candidates = listOf(
            "com.google.android.documentsui" to "com.android.documentsui.files.FilesActivity",
            "com.android.documentsui" to "com.android.documentsui.files.FilesActivity"
        )
        for ((pkg, cls) in candidates) {
            try {
                val intent = Intent().apply {
                    setClassName(pkg, cls)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            } catch (_: Throwable) {
            }
        }
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            Toast.makeText(context, "System Files app is unavailable on this build", Toast.LENGTH_SHORT).show()
        }
    }

    fun openFileWithSystem(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = getMimeType(file.name)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            Toast.makeText(context, "No app available to open ${file.name}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = getMimeType(file.name)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) {
            Toast.makeText(context, "Unable to share file", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    fun readClipboard(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val item = cm.primaryClip?.getItemAt(0) ?: return null
        return item.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
    }

    fun computeDigest(file: File, algorithm: String, maxBytes: Long = Long.MAX_VALUE): String {
        val md = MessageDigest.getInstance(algorithm)
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (total < maxBytes) {
                val toRead = minOf(buf.size.toLong(), maxBytes - total).toInt()
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                md.update(buf, 0, n)
                total += n
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun getLocalIpAddresses(): List<String> {
        val ips = mutableListOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ips
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                for (addr in addrs) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            ips.add(ip)
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return ips.distinct()
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    fun looksLikeUrl(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("http://", ignoreCase = true) ||
            t.startsWith("https://", ignoreCase = true) ||
            (t.contains('.') && !t.contains(' ') && t.length < 2048 &&
                Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$").matches(t))
    }

    fun normalizeUrl(text: String): String {
        val t = text.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    fun isRestrictedAndroidDataPath(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        return normalized.contains("/Android/data") || normalized.contains("/Android/obb")
    }

    fun isRootSystemPath(path: String): Boolean {
        return path == "/" || (!path.startsWith("/storage") && !path.startsWith("/sdcard"))
    }
}
