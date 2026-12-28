package com.omnivault.explorer.core

import java.io.File

/**
 * Pure-Kotlin Phase 9 crash diagnostics helper (zero Android framework deps, JVM-testable):
 * - Caps stack traces to prevent unbounded disk bloat
 * - Keeps a rolling history of the latest [MAX_ENTRIES] crash entries
 * - Scrubs common sensitive query/header parameters before persisting to disk
 */
object CrashReportStore {
    const val MAX_ENTRIES = 5
    const val MAX_TRACE_CHARS = 8_000
    const val ENTRY_DELIMITER = "\n---OMNIVAULT_CRASH_SEP---\n"

    private val SECRET_PATTERNS = listOf(
        Regex("(?i)(password|passwd|pwd|token|pin|secret|apikey|api_key)=([^&\\s]+)") to "$1=[REDACTED]",
        Regex("(?i)(Authorization:\\s*(?:Basic|Bearer)\\s+)([^\\s\\r\\n]+)") to "$1[REDACTED]"
    )

    fun sanitize(raw: String): String {
        var out = raw
        for ((rx, repl) in SECRET_PATTERNS) {
            out = rx.replace(out, repl)
        }
        return if (out.length > MAX_TRACE_CHARS) {
            out.take(MAX_TRACE_CHARS) + "\n...[truncated]"
        } else out
    }

    fun formatEntry(
        timestamp: String,
        versionName: String,
        versionCode: Int,
        apiLevel: Int,
        threadName: String,
        stackTrace: String
    ): String {
        val header = "[$timestamp] v$versionName ($versionCode) • API $apiLevel • Thread: $threadName"
        return "$header\n${sanitize(stackTrace)}"
    }

    fun appendRolling(historyFile: File, formattedEntry: String) {
        val existing = runCatching {
            if (historyFile.exists()) historyFile.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
        val parts = existing
            .split(ENTRY_DELIMITER)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()
        parts.add(0, formattedEntry.trim())
        val trimmed = parts.take(MAX_ENTRIES)
        historyFile.parentFile?.mkdirs()
        historyFile.writeText(trimmed.joinToString(ENTRY_DELIMITER), Charsets.UTF_8)
    }

    fun readEntries(historyFile: File): List<String> {
        if (!historyFile.exists() || historyFile.length() == 0L) return emptyList()
        return runCatching {
            historyFile.readText(Charsets.UTF_8)
                .split(ENTRY_DELIMITER)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
    }
}
