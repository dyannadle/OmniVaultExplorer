package com.omnivault.explorer.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

enum class BatchConvertMode(val label: String, val outExt: String) {
    IMG_TO_JPG("Images → JPG", "jpg"),
    IMG_TO_WEBP("Images → WEBP", "webp"),
    IMG_TO_PNG("Images → PNG", "png"),
    CSV_TO_JSON("CSV → JSON", "json"),
    TXT_TO_HTML("TXT / MD → HTML", "html")
}

/**
 * Pure-Kotlin data/text converters + Android Bitmap batch image converter
 * + lightweight syntax keyword classifier for CodeEditorDialog.
 */
object BatchConverter {

    fun convertFile(
        src: File,
        outDir: File,
        mode: BatchConvertMode,
        quality: Int = 85,
        maxDim: Int = 1920,
        prefix: String = ""
    ): Result<File> = runCatching {
        require(src.exists() && src.isFile) { "File not found: ${src.name}" }
        outDir.mkdirs()
        val outName = "${prefix}${src.nameWithoutExtension}.${mode.outExt}"
        val outFile = File(outDir, outName)

        when (mode) {
            BatchConvertMode.CSV_TO_JSON -> {
                val json = csvToJson(src.readText(Charsets.UTF_8))
                outFile.writeText(json, Charsets.UTF_8)
                outFile
            }
            BatchConvertMode.TXT_TO_HTML -> {
                val html = textToHtmlDocument(src.name, src.readText(Charsets.UTF_8))
                outFile.writeText(html, Charsets.UTF_8)
                outFile
            }
            BatchConvertMode.IMG_TO_JPG, BatchConvertMode.IMG_TO_WEBP, BatchConvertMode.IMG_TO_PNG -> {
                val decoded = BitmapFactory.decodeFile(src.absolutePath) ?: error("Not a readable image")
                val scaled = if (maxDim > 0 && maxOf(decoded.width, decoded.height) > maxDim) {
                    val ratio = maxDim.toFloat() / maxOf(decoded.width, decoded.height)
                    Bitmap.createScaledBitmap(decoded, (decoded.width * ratio).toInt().coerceAtLeast(1), (decoded.height * ratio).toInt().coerceAtLeast(1), true)
                } else decoded
                val fmt = when (mode) {
                    BatchConvertMode.IMG_TO_PNG -> Bitmap.CompressFormat.PNG
                    BatchConvertMode.IMG_TO_WEBP -> if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                    else -> Bitmap.CompressFormat.JPEG
                }
                FileOutputStream(outFile).use { scaled.compress(fmt, quality.coerceIn(10, 100), it) }
                outFile
            }
        }
    }

    /** Pure-Kotlin RFC-4180 CSV → strict JSON array of objects (JVM-testable). */
    fun csvToJson(csvText: String): String {
        val rows = DocumentParsers.parseCsv(csvText, maxRows = 5_000)
        if (rows.isEmpty()) return "[]"
        val headers = rows.first()
        val data = rows.drop(1)
        val sb = StringBuilder("[\n")
        data.forEachIndexed { rIdx, row ->
            sb.append("  {")
            headers.forEachIndexed { cIdx, h ->
                val v = row.getOrNull(cIdx).orEmpty()
                sb.append("${jsonEscape(h.trim())}: ${jsonEscape(v)}")
                if (cIdx < headers.lastIndex) sb.append(", ")
            }
            sb.append(if (rIdx < data.lastIndex) "},\n" else "}\n")
        }
        sb.append("]\n")
        return sb.toString()
    }

    /** Pure-Kotlin Markdown/Text → clean standalone HTML document (JVM-testable). */
    fun textToHtmlDocument(title: String, raw: String): String {
        val blocks = DocumentParsers.parseMarkdown(raw)
        val body = buildString {
            blocks.forEach { b ->
                when (b) {
                    is DocumentParsers.MdBlock.Heading -> append("<h${b.level}>${htmlEsc(b.text)}</h${b.level}>\n")
                    is DocumentParsers.MdBlock.Bullet -> append("<li>${htmlEsc(b.text)}</li>\n")
                    is DocumentParsers.MdBlock.Quote -> append("<blockquote>${htmlEsc(b.text)}</blockquote>\n")
                    is DocumentParsers.MdBlock.Code -> append("<pre><code>${htmlEsc(b.code)}</code></pre>\n")
                    DocumentParsers.MdBlock.Divider -> append("<hr/>\n")
                    is DocumentParsers.MdBlock.Paragraph -> append("<p>${htmlEsc(b.text)}</p>\n")
                }
            }
        }
        return """<!doctype html><html><head><meta charset="utf-8"><title>${htmlEsc(title)}</title>
<style>body{font-family:system-ui,sans-serif;max-width:760px;margin:24px auto;padding:0 16px;line-height:1.6;color:#e2e8f0;background:#0b1220;}
pre{background:#111c33;padding:12px;border-radius:8px;overflow:auto;}blockquote{border-left:3px solid #38bdf8;margin:8px 0;padding-left:12px;color:#94a3b8;}</style>
</head><body>$body</body></html>"""
    }

    /** Simple pure-Kotlin password generator with entropy strength label. */
    fun generatePassword(length: Int = 16, includeSymbols: Boolean = true): String {
        val letters = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val symbols = "!@#$%^&*()-_=+[]{}"
        val pool = if (includeSymbols) letters + symbols else letters
        val rng = java.security.SecureRandom()
        return (0 until length.coerceIn(6, 64)).map { pool[rng.nextInt(pool.length)] }.joinToString("")
    }

    fun passwordStrengthLabel(password: String): String {
        var score = 0
        if (password.length >= 8) score++
        if (password.length >= 12) score++
        if (password.any(Char::isUpperCase) && password.any(Char::isLowerCase)) score++
        if (password.any(Char::isDigit)) score++
        if (password.any { !it.isLetterOrDigit() }) score++
        return when {
            score >= 5 -> "Strong"
            score >= 3 -> "Good"
            score == 2 -> "Fair"
            else -> "Weak"
        }
    }

    fun isCodeOrMarkup(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("kt", "java", "py", "js", "ts", "jsx", "tsx", "c", "cpp", "h", "go", "rs", "sh", "sql", "xml", "html", "htm", "svg", "css", "yaml", "yml", "toml", "ini", "cfg", "properties", "gradle", "kts", "json", "md", "txt", "log", "csv")
    }

    fun isMarkupPreviewable(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("html", "htm", "xml", "svg")
    }

    private fun htmlEsc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun jsonEscape(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\""
}
