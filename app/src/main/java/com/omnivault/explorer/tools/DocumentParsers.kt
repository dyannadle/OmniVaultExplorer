package com.omnivault.explorer.tools

/**
 * Pure-Kotlin structured document parsers (no Android framework dependencies) so
 * CSV table parsing, JSON validation/pretty-formatting, and Markdown block parsing
 * work identically on Android devices and JVM unit tests.
 */
object DocumentParsers {

    // -------------------- CSV (RFC-4180 aware) --------------------
    fun parseCsv(text: String, maxRows: Int = 500): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length
        while (i < len && rows.size < maxRows) {
            val ch = text[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < len && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    currentRow.add(field.toString())
                    field.clear()
                }
                ch == '\r' -> {
                    if (i + 1 < len && text[i + 1] == '\n') i++
                    currentRow.add(field.toString())
                    field.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                ch == '\n' -> {
                    currentRow.add(field.toString())
                    field.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> field.append(ch)
            }
            i++
        }
        if ((field.isNotEmpty() || currentRow.isNotEmpty()) && rows.size < maxRows) {
            currentRow.add(field.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }

    // -------------------- JSON validator & formatter --------------------
    fun formatJson(raw: String, indentSpaces: Int = 2): Result<String> = runCatching {
        val parser = MiniJsonParser(raw)
        parser.validate()
        prettyPrintJson(raw, indentSpaces)
    }

    fun minifyJson(raw: String): Result<String> = runCatching {
        val parser = MiniJsonParser(raw)
        parser.validate()
        val out = StringBuilder(raw.length)
        var inStr = false
        var esc = false
        for (c in raw) {
            if (inStr) {
                out.append(c)
                if (esc) esc = false
                else if (c == '\\') esc = true
                else if (c == '"') inStr = false
            } else {
                when {
                    c == '"' -> { inStr = true; out.append(c) }
                    c.isWhitespace() -> {}
                    else -> out.append(c)
                }
            }
        }
        out.toString()
    }

    private fun prettyPrintJson(raw: String, indentSpaces: Int): String {
        val out = StringBuilder(raw.length + 64)
        val unit = " ".repeat(indentSpaces)
        var depth = 0
        var inStr = false
        var esc = false
        for (i in raw.indices) {
            val c = raw[i]
            if (inStr) {
                out.append(c)
                if (esc) esc = false
                else if (c == '\\') esc = true
                else if (c == '"') inStr = false
                continue
            }
            when (c) {
                '"' -> { inStr = true; out.append(c) }
                '{', '[' -> {
                    out.append(c)
                    val nextNonWs = raw.substring(i + 1).firstOrNull { !it.isWhitespace() }
                    if (nextNonWs != '}' && nextNonWs != ']') {
                        depth++
                        out.append('\n').append(unit.repeat(depth))
                    }
                }
                '}', ']' -> {
                    val prevNonWs = out.lastOrNull { !it.isWhitespace() }
                    if (prevNonWs != '{' && prevNonWs != '[') {
                        depth = (depth - 1).coerceAtLeast(0)
                        out.append('\n').append(unit.repeat(depth))
                    }
                    out.append(c)
                }
                ',' -> out.append(",\n").append(unit.repeat(depth))
                ':' -> out.append(": ")
                else -> if (!c.isWhitespace()) out.append(c)
            }
        }
        return out.toString()
    }

    private class MiniJsonParser(private val s: String) {
        private var pos = 0

        fun validate() {
            skipWs()
            if (pos >= s.length) error("Empty JSON input")
            parseValue()
            skipWs()
            if (pos < s.length) error("Unexpected trailing character '${s[pos]}' at index $pos")
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun parseValue() {
            skipWs()
            if (pos >= s.length) error("Unexpected end of JSON")
            when (s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expect("true")
                'f' -> expect("false")
                'n' -> expect("null")
                '-', in '0'..'9' -> parseNumber()
                else -> error("Invalid token '${s[pos]}' at index $pos")
            }
        }

        private fun parseObject() {
            pos++ // '{'
            skipWs()
            if (pos < s.length && s[pos] == '}') { pos++; return }
            while (true) {
                skipWs()
                if (pos >= s.length || s[pos] != '"') error("Expected string key at index $pos")
                parseString()
                skipWs()
                if (pos >= s.length || s[pos] != ':') error("Expected ':' at index $pos")
                pos++
                parseValue()
                skipWs()
                if (pos >= s.length) error("Unterminated object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> { pos++; return }
                    else -> error("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray() {
            pos++ // '['
            skipWs()
            if (pos < s.length && s[pos] == ']') { pos++; return }
            while (true) {
                parseValue()
                skipWs()
                if (pos >= s.length) error("Unterminated array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> { pos++; return }
                    else -> error("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseString() {
            pos++ // '"'
            while (pos < s.length) {
                val c = s[pos++]
                if (c == '\\') {
                    if (pos >= s.length) error("Unterminated escape sequence")
                    pos++
                } else if (c == '"') return
            }
            error("Unterminated string")
        }

        private fun parseNumber() {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos].isDigit()) pos++
            if (pos < s.length && s[pos] == '.') {
                pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (s.substring(start, pos).toDoubleOrNull() == null) error("Invalid number at index $start")
        }

        private fun expect(lit: String) {
            if (!s.startsWith(lit, pos)) error("Expected '$lit' at index $pos")
            pos += lit.length
        }
    }

    // -------------------- Markdown block parser --------------------
    sealed interface MdBlock {
        data class Heading(val level: Int, val text: String) : MdBlock
        data class Bullet(val text: String) : MdBlock
        data class Quote(val text: String) : MdBlock
        data class Code(val code: String) : MdBlock
        data object Divider : MdBlock
        data class Paragraph(val text: String) : MdBlock
    }

    fun parseMarkdown(markdown: String): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val lines = markdown.replace("\r\n", "\n").lines()
        var inCode = false
        val codeBuf = StringBuilder()

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                if (inCode) {
                    blocks.add(MdBlock.Code(codeBuf.toString().trimEnd('\n')))
                    codeBuf.clear()
                    inCode = false
                } else {
                    inCode = true
                }
                continue
            }
            if (inCode) {
                codeBuf.append(line).append('\n')
                continue
            }
            when {
                trimmed.isEmpty() -> {}
                trimmed == "---" || trimmed == "***" -> blocks.add(MdBlock.Divider)
                trimmed.startsWith("### ") -> blocks.add(MdBlock.Heading(3, trimmed.removePrefix("### ")))
                trimmed.startsWith("## ") -> blocks.add(MdBlock.Heading(2, trimmed.removePrefix("## ")))
                trimmed.startsWith("# ") -> blocks.add(MdBlock.Heading(1, trimmed.removePrefix("# ")))
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> blocks.add(MdBlock.Bullet(trimmed.substring(2)))
                trimmed.startsWith("> ") -> blocks.add(MdBlock.Quote(trimmed.removePrefix("> ")))
                else -> blocks.add(MdBlock.Paragraph(trimmed))
            }
        }
        if (inCode && codeBuf.isNotEmpty()) {
            blocks.add(MdBlock.Code(codeBuf.toString().trimEnd('\n')))
        }
        return blocks
    }
}
