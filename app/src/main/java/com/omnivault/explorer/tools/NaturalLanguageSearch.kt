package com.omnivault.explorer.tools

import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileSource
import com.omnivault.explorer.core.FileUtils
import java.io.File
import java.util.Locale

enum class SearchMediaKind(val label: String) {
    VIDEO("Videos"),
    IMAGE("Images"),
    AUDIO("Audio"),
    PDF("PDFs"),
    DOCUMENT("Documents"),
    APK("APKs"),
    ARCHIVE("Archives"),
    SPREADSHEET("Spreadsheets"),
    CODE("Code / Data")
}

data class ParsedSearchFilter(
    val rawQuery: String,
    val mediaKind: SearchMediaKind? = null,
    val minSizeBytes: Long? = null,
    val maxSizeBytes: Long? = null,
    val modifiedWithinDays: Int? = null,
    val olderThanDays: Int? = null,
    val folderHint: String? = null,
    val keywords: List<String> = emptyList()
) {
    fun describeChips(): List<String> {
        val chips = mutableListOf<String>()
        mediaKind?.let { chips.add("Type: ${it.label}") }
        minSizeBytes?.let { chips.add("Size ≥ ${formatSizeShort(it)}") }
        maxSizeBytes?.let { chips.add("Size ≤ ${formatSizeShort(it)}") }
        modifiedWithinDays?.let { chips.add("Modified ≤ ${it}d") }
        olderThanDays?.let { chips.add("Older than ${it}d") }
        folderHint?.let { chips.add("Folder: $it") }
        keywords.forEach { chips.add("Text: $it") }
        return chips
    }

    private fun formatSizeShort(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> "${bytes / (1024L * 1024L * 1024L)} GB"
        bytes >= 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }
}

/**
 * Pure-Kotlin natural-language local file search parser & matcher (zero Android framework deps).
 * Example queries:
 * - "large videos over 50MB"
 * - "PDFs from last 7 days in Download"
 * - "APKs older than 30 days"
 * - "invoice under 5mb"
 */
object NaturalLanguageSearch {

    private val FILLER_WORDS = setOf(
        "find", "show", "me", "all", "my", "the", "files", "file", "from", "with", "that", "are", "is",
        "in", "on", "of", "and", "or", "for", "last", "past", "older", "than", "larger", "bigger",
        "greater", "over", "above", "under", "below", "smaller", "less", "at", "least", "most",
        "this", "large", "big", "huge", "small", "tiny", "days", "day", "week", "weeks", "month",
        "months", "year", "years", "mb", "gb", "kb", "b", "size", "modified", "created"
    )

    fun parse(query: String): ParsedSearchFilter {
        var working = query.trim().lowercase(Locale.ROOT)
        if (working.isEmpty()) return ParsedSearchFilter(rawQuery = query)

        // 1. Media type
        val kind = when {
            Regex("\\b(videos?|movies?|mp4|mkv|clips?)\\b").containsMatchIn(working) -> SearchMediaKind.VIDEO
            Regex("\\b(photos?|images?|pictures?|pics?|screenshots?|jpg|png|webp)\\b").containsMatchIn(working) -> SearchMediaKind.IMAGE
            Regex("\\b(audio|music|songs?|mp3|recordings?)\\b").containsMatchIn(working) -> SearchMediaKind.AUDIO
            Regex("\\b(pdfs?)\\b").containsMatchIn(working) -> SearchMediaKind.PDF
            Regex("\\b(apks?|installers?|apps?)\\b").containsMatchIn(working) -> SearchMediaKind.APK
            Regex("\\b(archives?|zips?|tars?|gzip|rar|7z)\\b").containsMatchIn(working) -> SearchMediaKind.ARCHIVE
            Regex("\\b(spreadsheets?|csv|excel|xlsx?)\\b").containsMatchIn(working) -> SearchMediaKind.SPREADSHEET
            Regex("\\b(json|xml|markdown|md|code|scripts?)\\b").containsMatchIn(working) -> SearchMediaKind.CODE
            Regex("\\b(docs?|documents?|notes?|txt)\\b").containsMatchIn(working) -> SearchMediaKind.DOCUMENT
            else -> null
        }

        // 2. Size constraints
        var minBytes: Long? = null
        var maxBytes: Long? = null
        val sizeMinRx = Regex("(?:>=|>|over|above|larger than|bigger than|greater than|at least)\\s*(\\d+(?:\\.\\d+)?)\\s*(gb|mb|kb|b)")
        val sizeMaxRx = Regex("(?:<=|<|under|below|smaller than|less than|at most)\\s*(\\d+(?:\\.\\d+)?)\\s*(gb|mb|kb|b)")
        sizeMinRx.find(working)?.let { m ->
            minBytes = toBytes(m.groupValues[1], m.groupValues[2])
            working = working.replace(m.value, " ")
        }
        sizeMaxRx.find(working)?.let { m ->
            maxBytes = toBytes(m.groupValues[1], m.groupValues[2])
            working = working.replace(m.value, " ")
        }
        if (minBytes == null && maxBytes == null) {
            if (Regex("\\b(large|big|huge)\\b").containsMatchIn(working)) minBytes = 50L * 1024L * 1024L
            else if (Regex("\\bempty\\b").containsMatchIn(working)) maxBytes = 0L
        }

        // 3. Time ranges
        var withinDays: Int? = null
        var olderDays: Int? = null
        when {
            Regex("\\btoday\\b").containsMatchIn(working) -> withinDays = 1
            Regex("\\byesterday\\b").containsMatchIn(working) -> withinDays = 2
            Regex("\\bthis week\\b").containsMatchIn(working) -> withinDays = 7
            Regex("\\bthis month\\b").containsMatchIn(working) -> withinDays = 30
        }
        val withinRx = Regex("(?:last|past|within)\\s*(\\d+)\\s*(day|days|week|weeks|month|months|year|years)")
        withinRx.find(working)?.let { m ->
            withinDays = toDays(m.groupValues[1].toIntOrNull() ?: 1, m.groupValues[2])
            working = working.replace(m.value, " ")
        }
        val olderRx = Regex("older than\\s*(\\d+)\\s*(day|days|week|weeks|month|months|year|years)")
        olderRx.find(working)?.let { m ->
            olderDays = toDays(m.groupValues[1].toIntOrNull() ?: 1, m.groupValues[2])
            working = working.replace(m.value, " ")
        }

        // 4. Folder hint ("in Download", "in Movies", "in DCIM", etc.)
        var folderHint: String? = null
        val folderRx = Regex("\\bin\\s+([a-z0-9_\\-]+)\\b")
        folderRx.find(working)?.let { m ->
            folderHint = m.groupValues[1]
            working = working.replace(m.value, " ")
        }

        // 5. Remaining keywords (strip type words & filler)
        val typeWords = setOf(
            "video", "videos", "movie", "movies", "mp4", "mkv", "clip", "clips",
            "photo", "photos", "image", "images", "picture", "pictures", "pic", "pics", "screenshot", "screenshots", "jpg", "png", "webp",
            "audio", "music", "song", "songs", "mp3", "recording", "recordings",
            "pdf", "pdfs", "apk", "apks", "installer", "installers", "app", "apps",
            "archive", "archives", "zip", "zips", "tar", "tars", "gzip", "rar", "7z",
            "spreadsheet", "spreadsheets", "csv", "excel", "xls", "xlsx",
            "json", "xml", "markdown", "md", "code", "script", "scripts",
            "doc", "docs", "document", "documents", "note", "notes", "txt",
            "today", "yesterday", "empty"
        )
        val keywords = working
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 && it !in FILLER_WORDS && it !in typeWords && it.toLongOrNull() == null }
            .distinct()

        return ParsedSearchFilter(
            rawQuery = query,
            mediaKind = kind,
            minSizeBytes = minBytes,
            maxSizeBytes = maxBytes,
            modifiedWithinDays = withinDays,
            olderThanDays = olderDays,
            folderHint = folderHint,
            keywords = keywords
        )
    }

    fun matches(entry: FileEntry, filter: ParsedSearchFilter, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (entry.isDirectory) return false
        val nameLow = entry.name.lowercase(Locale.ROOT)
        val pathLow = entry.path.lowercase(Locale.ROOT)
        val ext = nameLow.substringAfterLast('.', "")

        filter.mediaKind?.let { kind ->
            val ok = when (kind) {
                SearchMediaKind.VIDEO -> FileUtils.isVideo(entry.name)
                SearchMediaKind.IMAGE -> FileUtils.isImage(entry.name)
                SearchMediaKind.AUDIO -> FileUtils.isAudio(entry.name)
                SearchMediaKind.PDF -> ext == "pdf"
                SearchMediaKind.APK -> ext == "apk"
                SearchMediaKind.ARCHIVE -> ext in setOf("zip", "tar", "gz", "tgz", "rar", "7z", "bz2", "xz")
                SearchMediaKind.SPREADSHEET -> ext in setOf("csv", "xls", "xlsx", "ods")
                SearchMediaKind.CODE -> ext in setOf("json", "xml", "md", "kt", "java", "py", "js", "ts", "html", "css", "yaml", "yml")
                SearchMediaKind.DOCUMENT -> ext in setOf("pdf", "doc", "docx", "txt", "md", "rtf", "csv", "xls", "xlsx", "ppt", "pptx")
            }
            if (!ok) return false
        }

        filter.minSizeBytes?.let { if (entry.size < it) return false }
        filter.maxSizeBytes?.let { if (entry.size > it) return false }

        val dayMs = 24L * 60L * 60L * 1000L
        filter.modifiedWithinDays?.let { days ->
            val cutoff = nowMs - days * dayMs
            if (entry.lastModified < cutoff) return false
        }
        filter.olderThanDays?.let { days ->
            val cutoff = nowMs - days * dayMs
            if (entry.lastModified <= 0L || entry.lastModified > cutoff) return false
        }

        filter.folderHint?.let { hint ->
            if (!pathLow.contains("/$hint/") && !pathLow.contains("\\$hint\\") && !pathLow.contains(hint)) {
                return false
            }
        }

        for (kw in filter.keywords) {
            if (!nameLow.contains(kw) && !pathLow.contains(kw)) return false
        }
        return true
    }

    /** Scans local shared storage for matching files (skips Android/data, Android/obb, Trash). */
    fun executeLocalSearch(rootPath: String, filter: ParsedSearchFilter, maxResults: Int = 200): List<FileEntry> {
        val nowMs = System.currentTimeMillis()
        val results = mutableListOf<FileEntry>()
        val queue = ArrayDeque<File>()
        queue.add(File(rootPath))
        var visitedDirs = 0
        while (queue.isNotEmpty() && visitedDirs < 12_000 && results.size < maxResults) {
            val dir = queue.removeFirst()
            visitedDirs++
            val children = try { dir.listFiles() } catch (_: Throwable) { null } ?: continue
            for (f in children) {
                val abs = f.absolutePath
                if (f.isDirectory) {
                    if (!abs.contains("/Android/data") && !abs.contains("/Android/obb") && !abs.contains(".omnivault_trash")) {
                        queue.add(f)
                    }
                    continue
                }
                val entry = FileEntry(
                    name = f.name,
                    path = abs,
                    isDirectory = false,
                    size = f.length(),
                    lastModified = f.lastModified(),
                    isHidden = f.name.startsWith("."),
                    source = FileSource.LOCAL
                )
                if (matches(entry, filter, nowMs)) {
                    results.add(entry)
                }
            }
        }
        return results.sortedByDescending { it.lastModified }
    }

    private fun toBytes(numStr: String, unit: String): Long {
        val value = numStr.toDoubleOrNull() ?: 0.0
        val mult = when (unit.lowercase(Locale.ROOT)) {
            "gb" -> 1024.0 * 1024.0 * 1024.0
            "mb" -> 1024.0 * 1024.0
            "kb" -> 1024.0
            else -> 1.0
        }
        return (value * mult).toLong()
    }

    private fun toDays(count: Int, unit: String): Int = when {
        unit.startsWith("year") -> count * 365
        unit.startsWith("month") -> count * 30
        unit.startsWith("week") -> count * 7
        else -> count
    }
}
