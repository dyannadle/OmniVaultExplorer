package com.omnivault.explorer.tools

import android.graphics.BitmapFactory
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.io.File
import java.util.zip.InflaterInputStream

/**
 * Offline scanner utilities:
 * 1. Real QR / Barcode decoder on any image file using bundled zxing-core (zero network!).
 * 2. Best-effort text extractor for uncompressed / FlateDecode digital PDFs.
 * Note: Raster photo OCR of printed/handwritten text is honestly marked as requiring
 * an optional ML Kit / Tesseract plugin.
 */
object SmartOcrEngine {

    fun decodeBarcodeOrQrFromImage(imageFile: File): Result<String> = runCatching {
        require(imageFile.exists() && imageFile.isFile) { "Image file not found" }
        val bmp = BitmapFactory.decodeFile(imageFile.absolutePath) ?: error("Unable to decode image")
        val maxDim = maxOf(bmp.width, bmp.height)
        val scaled = if (maxDim > 1400) {
            val s = 1400f / maxDim
            android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        } else bmp
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        val source = RGBLuminanceSource(scaled.width, scaled.height, pixels)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val decoded = MultiFormatReader().decode(bitmap)
        decoded.text
    }

    /** Pure-Kotlin literal text extractor for simple digital PDF streams (JVM-testable). */
    fun extractLiteralPdfText(pdfBytes: ByteArray): String {
        val raw = String(pdfBytes, Charsets.ISO_8859_1)
        val chunks = mutableListOf<String>()

        // 1. Direct uncompressed text operators (...) Tj
        collectPdfStrings(raw, chunks)

        // 2. Inflate FlateDecode streams safely (bounded size)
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
