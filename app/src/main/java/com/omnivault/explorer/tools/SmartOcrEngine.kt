package com.omnivault.explorer.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.InflaterInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 100% Offline Scanner & OCR Engine (NO external app, NO Play Services download, NO internet):
 * 1. Bundled Google ML Kit Text Recognition (Latin) for photos, screenshots, receipts & scanned PDFs.
 * 2. Real QR / Barcode decoder on any image file using bundled zxing-core.
 * 3. Fast pure-Kotlin text extractor for uncompressed / FlateDecode digital PDFs.
 * 4. Offline OCR-to-PDF exporter using Android's native PdfDocument API.
 */
object SmartOcrEngine {

    /** Offline ML Kit OCR on any image file (JPEG, PNG, WEBP, BMP). */
    suspend fun recognizeTextFromImage(imageFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(imageFile.exists() && imageFile.isFile) { "Image file not found" }
            val bmp = decodeScaledBitmap(imageFile, maxDim = 2200)
            recognizeTextFromBitmap(bmp).trim()
        }
    }

    /** Offline ML Kit OCR on a Bitmap (used for image OCR & scanned PDF pages). */
    suspend fun recognizeTextFromBitmap(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val input = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(input)
            .addOnSuccessListener { visionText ->
                recognizer.close()
                if (cont.isActive) cont.resume(visionText.text.orEmpty())
            }
            .addOnFailureListener { err ->
                recognizer.close()
                if (cont.isActive) cont.resumeWithException(err)
            }
        cont.invokeOnCancellation { runCatching { recognizer.close() } }
    }

    /**
     * Extracts text from any PDF (digital or scanned image PDF!):
     * tries fast literal/FlateDecode extraction first; if empty or forceOcr=true,
     * renders pages via PdfRenderer and runs bundled offline ML Kit OCR.
     */
    suspend fun extractTextFromPdfSmart(
        pdfFile: File,
        maxPages: Int = 8,
        forceOcr: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(pdfFile.exists() && pdfFile.isFile) { "PDF file not found" }
            if (!forceOcr) {
                val digital = runCatching { extractLiteralPdfText(pdfFile.readBytes()) }.getOrDefault("")
                if (digital.length >= 24) {
                    return@runCatching digital
                }
            }
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val sb = StringBuilder()
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    val count = minOf(renderer.pageCount, maxPages.coerceAtLeast(1))
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val scale = 2.0f
                            val w = (page.width * scale).toInt().coerceIn(400, 2200)
                            val h = (page.height * scale).toInt().coerceIn(400, 2800)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val pageText = recognizeTextFromBitmap(bmp).trim()
                            bmp.recycle()
                            if (pageText.isNotBlank()) {
                                if (sb.isNotEmpty()) sb.append("\n\n")
                                sb.append("--- Page ${i + 1} ---\n").append(pageText)
                            }
                        }
                    }
                    if (renderer.pageCount > count) {
                        sb.append("\n\n(OCR capped at first $count of ${renderer.pageCount} pages.)")
                    }
                }
            }
            sb.toString().trim()
        }
    }

    /** Generates a clean multi-page PDF document from OCR/extracted text offline. */
    fun saveTextAsPdf(text: String, title: String, outFile: File): Result<File> = runCatching {
        outFile.parentFile?.mkdirs()
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        val lineHeight = 16f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 15f
            isFakeBoldText = true
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 11f
        }

        val maxCharsPerLine = 82
        val wrapped = mutableListOf<String>()
        text.replace("\r\n", "\n").split("\n").forEach { rawLine ->
            if (rawLine.isBlank()) {
                wrapped.add("")
            } else {
                var remaining = rawLine
                while (remaining.length > maxCharsPerLine) {
                    val cut = remaining.lastIndexOf(' ', maxCharsPerLine).takeIf { it > 20 } ?: maxCharsPerLine
                    wrapped.add(remaining.substring(0, cut).trimEnd())
                    remaining = remaining.substring(cut).trimStart()
                }
                if (remaining.isNotEmpty()) wrapped.add(remaining)
            }
        }

        val linesPerPage = ((pageHeight - margin * 2 - 28f) / lineHeight).toInt().coerceAtLeast(10)
        val totalPages = ((wrapped.size + linesPerPage - 1) / linesPerPage).coerceAtLeast(1)
        for (p in 0 until totalPages) {
            val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, p + 1).create()
            val page = doc.startPage(info)
            val canvas = page.canvas
            var y = margin + 12f
            if (p == 0) {
                canvas.drawText(title.take(64), margin, y, titlePaint)
                y += 24f
            }
            val slice = wrapped.drop(p * linesPerPage).take(linesPerPage)
            slice.forEach { line ->
                canvas.drawText(line, margin, y, bodyPaint)
                y += lineHeight
            }
            doc.finishPage(page)
        }
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        outFile
    }

    fun decodeBarcodeOrQrFromImage(imageFile: File): Result<String> = runCatching {
        require(imageFile.exists() && imageFile.isFile) { "Image file not found" }
        val scaled = decodeScaledBitmap(imageFile, maxDim = 1400)
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        val source = RGBLuminanceSource(scaled.width, scaled.height, pixels)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        MultiFormatReader().decode(bitmap).text
    }

    private fun decodeScaledBitmap(imageFile: File, maxDim: Int): Bitmap {
        val bmp = BitmapFactory.decodeFile(imageFile.absolutePath) ?: error("Unable to decode image")
        val biggest = maxOf(bmp.width, bmp.height)
        return if (biggest > maxDim) {
            val s = maxDim.toFloat() / biggest
            Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        } else bmp
    }

    /** Pure-Kotlin literal text extractor for simple digital PDF streams (JVM-testable). */
    fun extractLiteralPdfText(pdfBytes: ByteArray): String {
        val raw = String(pdfBytes, Charsets.ISO_8859_1)
        val chunks = mutableListOf<String>()

        collectPdfStrings(raw, chunks)

        val streamStartRx = Regex("stream\\r?\\n")
        var pos = 0
        var inflatedCount = 0
        while (inflatedCount < 40) {
            val m = streamStartRx.find(raw, pos) ?: break
            val start = m.range.last + 1
            val end = raw.indexOf("endstream", start)
            if (end < 0) break
            val slice = pdfBytes.copyOfRange(start, end)
            if (slice.size in 4..262_144) {
                runCatching {
                    val text = InflaterInputStream(slice.inputStream()).use { inf ->
                        val out = ByteArray(minOf(slice.size * 6, 131_072))
                        val n = inf.read(out)
                        if (n > 0) String(out, 0, n, Charsets.ISO_8859_1) else ""
                    }
                    if (text.contains("Tj") || text.contains("TJ")) {
                        collectPdfStrings(text, chunks)
                    }
                }
            }
            pos = end + 9
            inflatedCount++
        }
        return chunks.joinToString(" ").replace(Regex("\\s+"), " ").trim()
    }

    private fun collectPdfStrings(source: String, out: MutableList<String>) {
        val tjRx = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*Tj")
        for (m in tjRx.findAll(source)) {
            val unesc = m.groupValues[1]
                .replace("\\(", "(")
                .replace("\\)", ")")
                .replace("\\\\", "\\")
                .trim()
            if (unesc.length >= 2 && unesc.any { it.isLetterOrDigit() }) {
                out.add(unesc)
            }
        }
    }
}
