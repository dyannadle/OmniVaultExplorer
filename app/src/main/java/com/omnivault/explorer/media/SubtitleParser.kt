package com.omnivault.explorer.media

import java.io.File
import java.util.Locale

data class SubtitleCue(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

/**
 * Pure-Kotlin .SRT and .VTT subtitle parser (zero Android framework deps, JVM-testable).
 */
object SubtitleParser {

    private val TIME_LINE_RX = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )
    private val SHORT_VTT_RX = Regex(
        """(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2})[.,](\d{1,3})"""
    )
    private val TAG_RX = Regex("<[^>]+>")

    fun parse(raw: String): List<SubtitleCue> {
        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val blocks = text.split(Regex("\\n{2,}"))
        val cues = mutableListOf<SubtitleCue>()
        var nextIdx = 1

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            if (lines[0].startsWith("WEBVTT") || lines[0].startsWith("NOTE")) continue

            val timeLineIdx = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIdx < 0) continue

            val timeLine = lines[timeLineIdx]
            val parsedTimes = parseTimeRange(timeLine) ?: continue
            val bodyLines = lines.drop(timeLineIdx + 1)
                .map { TAG_RX.replace(it, "").trim() }
                .filter { it.isNotEmpty() }
            if (bodyLines.isEmpty()) continue

            cues.add(
                SubtitleCue(
                    index = nextIdx++,
                    startMs = parsedTimes.first,
                    endMs = parsedTimes.second,
                    text = bodyLines.joinToString("\n")
                )
            )
        }
        return cues.sortedBy { it.startMs }
    }

    fun findCueAt(cues: List<SubtitleCue>, positionMs: Long): SubtitleCue? {
        if (cues.isEmpty()) return null
        var lo = 0
        var hi = cues.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val c = cues[mid]
            when {
                positionMs < c.startMs -> hi = mid - 1
                positionMs > c.endMs -> lo = mid + 1
                else -> return c
            }
        }
        return null
    }

    fun findCompanionSubtitle(videoFile: File): File? {
        val parent = videoFile.parentFile ?: return null
        val base = videoFile.nameWithoutExtension
        val candidates = listOf("$base.srt", "$base.vtt", "$base.en.srt", "$base.en.vtt")
        return candidates.map { File(parent, it) }.firstOrNull { it.exists() && it.isFile }
    }

    fun formatTimestamp(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun parseTimeRange(line: String): Pair<Long, Long>? {
        TIME_LINE_RX.find(line)?.let { m ->
            val s = toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
            val e = toMs(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8])
            return if (e >= s) s to e else null
        }
        SHORT_VTT_RX.find(line)?.let { m ->
            val s = toMs("0", m.groupValues[1], m.groupValues[2], m.groupValues[3])
            val e = toMs("0", m.groupValues[4], m.groupValues[5], m.groupValues[6])
            return if (e >= s) s to e else null
        }
        return null
    }

    private fun toMs(h: String, m: String, s: String, ms: String): Long {
        val hh = h.toLongOrNull() ?: 0L
        val mm = m.toLongOrNull() ?: 0L
        val ss = s.toLongOrNull() ?: 0L
        val millis = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((hh * 3600L + mm * 60L + ss) * 1000L) + millis
    }
}
