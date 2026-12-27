package com.omnivault.explorer.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.util.Base64
import com.omnivault.explorer.core.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class ImageCompressResult(
    val outputFile: File,
    val originalBytes: Long,
    val compressedBytes: Long,
    val width: Int,
    val height: Int
) {
    val savedPercent: Int
        get() = if (originalBytes > 0L) (((originalBytes - compressedBytes).coerceAtLeast(0L) * 100) / originalBytes).toInt() else 0
}

data class OrganizePreview(
    val categoryCounts: Map<String, Int>,
    val totalMovable: Int
)

data class SpeedTestResult(
    val targetUrl: String,
    val mbTransferred: Double,
    val elapsedMs: Long,
    val mbPerSec: Double,
    val mbps: Double,
    val latencyMs: Long,
    val error: String? = null
)

object PowerUtilities {

    suspend fun compressImage(
        inputFile: File,
        quality: Int = 78,
        maxWidthPx: Int = 1440,
        useWebp: Boolean = false
    ): Result<ImageCompressResult> = withContext(Dispatchers.IO) {
        runCatching {
            val origBytes = inputFile.length()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(inputFile.absolutePath, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid image file" }

            var sample = 1
            if (maxWidthPx > 0) {
                while (bounds.outWidth / sample > maxWidthPx * 2) sample *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                inputFile.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: error("Could not decode image")

            val finalBmp = if (maxWidthPx > 0 && decoded.width > maxWidthPx) {
                val ratio = maxWidthPx.toFloat() / decoded.width.toFloat()
                val newH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, maxWidthPx, newH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else decoded

            val outDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "OmniVault_Compressed"
            ).apply { mkdirs() }
            val ext = if (useWebp) "webp" else "jpg"
            val outFile = File(outDir, "${inputFile.nameWithoutExtension}_q${quality}.$ext")
            val format = if (useWebp) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY
                else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            } else Bitmap.CompressFormat.JPEG

            FileOutputStream(outFile).use { out ->
                finalBmp.compress(format, quality.coerceIn(20, 98), out)
            }
            val w = finalBmp.width
            val h = finalBmp.height
            finalBmp.recycle()

            ImageCompressResult(
                outputFile = outFile,
                originalBytes = origBytes,
                compressedBytes = outFile.length(),
                width = w,
                height = h
            )
        }
    }

    suspend fun exportTextToPdf(title: String, body: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "OmniVault_Docs"
            ).apply { mkdirs() }
            val safeTitle = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "OmniVault_Note_${System.currentTimeMillis()}" }
            val outFile = File(outDir, "$safeTitle.pdf")

            val pageW = 595 // A4 pt
            val pageH = 842
            val margin = 42f
            val doc = PdfDocument()
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 18f
                isFakeBoldText = true
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 11.5f
            }

            val maxChars = 78
            val wrappedLines = mutableListOf<String>()
            body.replace("\r\n", "\n").split("\n").forEach { para ->
                if (para.isEmpty()) {
                    wrappedLines.add("")
                } else {
                    var rem = para
                    while (rem.length > maxChars) {
                        val split = rem.lastIndexOf(' ', maxChars).takeIf { it > 20 } ?: maxChars
                        wrappedLines.add(rem.substring(0, split).trimEnd())
                        rem = rem.substring(split).trimStart()
                    }
                    wrappedLines.add(rem)
                }
            }

            val lineHeight = 16f
            var lineIdx = 0
            var pageNum = 1
            while (lineIdx < wrappedLines.size || pageNum == 1) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create()
                val page = doc.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                var y = margin + 16f
                if (pageNum == 1) {
                    canvas.drawText(title.take(55), margin, y, titlePaint)
                    y += 26f
                }
                while (lineIdx < wrappedLines.size && y < pageH - margin) {
                    canvas.drawText(wrappedLines[lineIdx], margin, y, bodyPaint)
                    y += lineHeight
                    lineIdx++
                }
                doc.finishPage(page)
                pageNum++
                if (lineIdx >= wrappedLines.size) break
            }
            FileOutputStream(outFile).use { doc.writeTo(it) }
            doc.close()
            outFile
        }
    }

    private fun categoryForFile(name: String): String = when {
        FileUtils.isVideo(name) -> "Videos"
        FileUtils.isImage(name) -> "Images"
        FileUtils.isAudio(name) -> "Audio"
        FileUtils.isApk(name) -> "APKs"
        FileUtils.isPdf(name) || FileUtils.isDoc(name) || FileUtils.isTextLike(name) -> "Documents"
        FileUtils.isArchive(name) -> "Archives"
        else -> "Other"
    }

    suspend fun previewOrganizeFolder(folder: File): OrganizePreview = withContext(Dispatchers.IO) {
        val counts = linkedMapOf<String, Int>()
        var total = 0
        folder.listFiles()?.forEach { f ->
            if (f.isFile && !f.name.startsWith(".")) {
                val cat = categoryForFile(f.name)
                counts[cat] = (counts[cat] ?: 0) + 1
                total++
            }
        }
        OrganizePreview(counts, total)
    }

    suspend fun organizeFolder(folder: File): Int = withContext(Dispatchers.IO) {
        var moved = 0
        folder.listFiles()?.forEach { f ->
            if (!f.isFile || f.name.startsWith(".")) return@forEach
            val cat = categoryForFile(f.name)
            val dstDir = File(folder, cat).apply { mkdirs() }
            var dst = File(dstDir, f.name)
            if (dst.exists()) {
                dst = File(dstDir, "${f.nameWithoutExtension}_${System.currentTimeMillis() % 10000}.${f.extension}")
            }
            if (f.renameTo(dst) || runCatching { f.copyTo(dst, true); f.delete() }.isSuccess) {
                moved++
            }
        }
        moved
    }

    suspend fun runLanSpeedTest(ip: String, port: Int = 8080, mb: Int = 4): SpeedTestResult = withContext(Dispatchers.IO) {
        val urlStr = "http://$ip:$port/api/speedtest?mb=$mb"
        try {
            val tPing = System.currentTimeMillis()
            val pingConn = (URL("http://$ip:$port/api/info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
            }
            runCatching { pingConn.responseCode; pingConn.disconnect() }
            val latency = (System.currentTimeMillis() - tPing).coerceAtLeast(1L)

            val t0 = System.currentTimeMillis()
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 20_000
                useCaches = false
            }
            var total = 0L
            conn.inputStream.use { inp ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    total += n
                }
            }
            conn.disconnect()
            val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            val mbDone = total.toDouble() / (1024.0 * 1024.0)
            val mbPerSec = mbDone / (elapsed / 1000.0)
            SpeedTestResult(urlStr, mbDone, elapsed, mbPerSec, mbPerSec * 8.0, latency)
        } catch (t: Throwable) {
            SpeedTestResult(urlStr, 0.0, 0L, 0.0, 0.0, 0L, error = t.message ?: "Host unreachable (start TV Server on target)")
        }
    }

    fun hashText(text: String, algorithm: String): String {
        val md = MessageDigest.getInstance(algorithm)
        return md.digest(text.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun base64Encode(text: String): String = Base64.encodeToString(text.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)

    fun base64Decode(text: String): String = try {
        String(Base64.decode(text.trim(), Base64.DEFAULT), StandardCharsets.UTF_8)
    } catch (_: Throwable) {
        "Invalid Base64 input"
    }

    fun urlEncode(text: String): String = runCatching { URLEncoder.encode(text, "UTF-8") }.getOrDefault(text)

    fun urlDecode(text: String): String = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)

    fun diffLines(left: String, right: String): List<Pair<Char, String>> {
        val a = left.lines()
        val b = right.lines()
        val max = maxOf(a.size, b.size)
        val out = mutableListOf<Pair<Char, String>>()
        for (i in 0 until max) {
            val l = a.getOrNull(i)
            val r = b.getOrNull(i)
            when {
                l == r -> out.add('=' to "${i + 1}: ${l.orEmpty()}")
                l != null && r == null -> out.add('-' to "${i + 1}: $l")
                l == null && r != null -> out.add('+' to "${i + 1}: $r")
                else -> {
                    out.add('-' to "${i + 1}: $l")
                    out.add('+' to "${i + 1}: $r")
                }
            }
        }
        return out
    }
}
