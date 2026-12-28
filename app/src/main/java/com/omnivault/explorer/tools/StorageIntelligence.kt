package com.omnivault.explorer.tools

import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.StorageAnalysis
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class FolderUsage(
    val name: String,
    val path: String,
    val bytes: Long,
    val fileCount: Int,
    val colorHex: Long
)

enum class CleanupActionType {
    CLEAN_EMPTY_FOLDERS,
    REVIEW_DUPLICATES,
    OPEN_FOLDER,
    REVIEW_LARGE_FILES
}

enum class RecommendationSeverity {
    INFO,
    MEDIUM,
    HIGH
}

data class CleanupRecommendation(
    val id: String,
    val title: String,
    val subtitle: String,
    val estimatedBytes: Long,
    val actionType: CleanupActionType,
    val actionLabel: String,
    val targetPath: String? = null,
    val severity: RecommendationSeverity = RecommendationSeverity.MEDIUM
)

data class TreemapNode(
    val label: String,
    val path: String?,
    val bytes: Long,
    val colorHex: Long,
    val isFolder: Boolean
)

data class TreemapRect(
    val node: TreemapNode,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
)

/**
 * Pure-Kotlin Phase 5 Storage Intelligence engine (zero Android framework deps):
 * - Recursive binary-split Treemap layout with healthy aspect ratios
 * - Actionable cleanup recommendations
 * - Scan-over-scan delta computation
 * - RFC-4180 CSV & strict JSON report exporters
 */
object StorageIntelligence {

    val FOLDER_PALETTE = longArrayOf(
        0xFF38BDF8L, // Cyan
        0xFF34D399L, // Green
        0xFFA78BFAL, // Violet
        0xFFFBBF24L, // Amber
        0xFFFB923CL, // Orange
        0xFFF472B6L, // Pink
        0xFF60A5FAL, // Blue
        0xFFFB7185L, // Rose
        0xFF2DD4BFL, // Teal
        0xFFC084FCL, // Purple
        0xFF818CF8L, // Indigo
        0xFF94A3B8L  // Slate
    )

    private const val LARGE_FILE_BYTES = 100L * 1024L * 1024L
    private const val STALE_APK_DAYS_MS = 14L * 24L * 60L * 60L * 1000L

    /** Computes a bounded binary-split treemap layout filling [width] x [height]. */
    fun computeTreemapLayout(
        nodes: List<TreemapNode>,
        width: Float,
        height: Float
    ): List<TreemapRect> {
        if (width <= 0f || height <= 0f) return emptyList()
        val positive = nodes.filter { it.bytes > 0L }.sortedByDescending { it.bytes }
        if (positive.isEmpty()) return emptyList()
        val out = mutableListOf<TreemapRect>()
        splitTreemap(positive, 0f, 0f, width, height, out)
        return out
    }

    private fun splitTreemap(
        items: List<TreemapNode>,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        out: MutableList<TreemapRect>
    ) {
        if (items.isEmpty() || w <= 0f || h <= 0f) return
        if (items.size == 1) {
            out.add(TreemapRect(items[0], x, y, w, h))
            return
        }
        val total = items.sumOf { it.bytes }.toDouble()
        if (total <= 0.0) return

        // Find split point closest to 50% weight so both halves stay visually balanced
        val half = total / 2.0
        var acc = 0.0
        var splitIdx = 1
        var bestDiff = Double.MAX_VALUE
        for (i in 0 until items.size - 1) {
            acc += items[i].bytes.toDouble()
            val diff = kotlin.math.abs(half - acc)
            if (diff < bestDiff) {
                bestDiff = diff
                splitIdx = i + 1
            } else {
                break
            }
        }

        val left = items.subList(0, splitIdx)
        val right = items.subList(splitIdx, items.size)
        val ratio = (left.sumOf { it.bytes }.toDouble() / total).toFloat().coerceIn(0.05f, 0.95f)

        if (w >= h) {
            val lw = w * ratio
            splitTreemap(left, x, y, lw, h, out)
            splitTreemap(right, x + lw, y, w - lw, h, out)
        } else {
            val lh = h * ratio
            splitTreemap(left, x, y, w, lh, out)
            splitTreemap(right, x, y + lh, w, h - lh, out)
        }
    }

    /** Generates prioritized, safe cleanup suggestions based on scanned metadata. */
    fun buildCleanupRecommendations(
        analysis: StorageAnalysis,
        nowMs: Long = System.currentTimeMillis()
    ): List<CleanupRecommendation> {
        val recs = mutableListOf<CleanupRecommendation>()

        if (analysis.duplicates.isNotEmpty() && analysis.reclaimableDuplicateBytes > 0L) {
            val extraFiles = analysis.duplicates.sumOf { (it.files.size - 1).coerceAtLeast(0) }
            recs.add(
                CleanupRecommendation(
                    id = "duplicates",
                    title = "Remove $extraFiles duplicate file(s)",
                    subtitle = "${analysis.duplicates.size} identical SHA-256 group(s) found. Extra copies can be safely moved to Recycle Bin.",
                    estimatedBytes = analysis.reclaimableDuplicateBytes,
                    actionType = CleanupActionType.REVIEW_DUPLICATES,
                    actionLabel = "Review",
                    severity = if (analysis.reclaimableDuplicateBytes >= 100L * 1024L * 1024L) {
                        RecommendationSeverity.HIGH
                    } else RecommendationSeverity.MEDIUM
                )
            )
        }

        val oldApks = analysis.largestFiles.filter {
            it.name.lowercase(Locale.ROOT).endsWith(".apk") &&
                (it.lastModified <= 0L || (nowMs - it.lastModified) >= STALE_APK_DAYS_MS)
        }
        if (oldApks.isNotEmpty()) {
            val apkBytes = oldApks.sumOf { it.size }
            recs.add(
                CleanupRecommendation(
                    id = "old_apks",
                    title = "Review ${oldApks.size} large APK installer(s)",
                    subtitle = "Installers already installed or older than 14 days can usually be removed.",
                    estimatedBytes = apkBytes,
                    actionType = CleanupActionType.OPEN_FOLDER,
                    actionLabel = "Open",
                    targetPath = oldApks.first().path.substringBeforeLast('/', ""),
                    severity = RecommendationSeverity.MEDIUM
                )
            )
        }

        val largeFiles = analysis.largestFiles.filter { it.size >= LARGE_FILE_BYTES }
        if (largeFiles.isNotEmpty()) {
            recs.add(
                CleanupRecommendation(
                    id = "large_files",
                    title = "${largeFiles.size} file(s) over 100 MB",
                    subtitle = "Top consumer: ${largeFiles.first().name}. Move seldom-used videos or archives to SD/PC.",
                    estimatedBytes = largeFiles.sumOf { it.size },
                    actionType = CleanupActionType.REVIEW_LARGE_FILES,
                    actionLabel = "Inspect",
                    severity = if (largeFiles.size >= 3) RecommendationSeverity.HIGH else RecommendationSeverity.INFO
                )
            )
        }

        val downloadFolder = analysis.folders.firstOrNull {
            it.name.equals("Download", ignoreCase = true) || it.name.equals("Downloads", ignoreCase = true)
        }
        if (downloadFolder != null && downloadFolder.bytes >= 200L * 1024L * 1024L) {
            recs.add(
                CleanupRecommendation(
                    id = "downloads_bloat",
                    title = "Trim ${downloadFolder.name}/ (${downloadFolder.fileCount} files)",
                    subtitle = "Your Downloads folder is holding substantial space. Auto-organize or archive old files.",
                    estimatedBytes = downloadFolder.bytes,
                    actionType = CleanupActionType.OPEN_FOLDER,
                    actionLabel = "Open",
                    targetPath = downloadFolder.path,
                    severity = RecommendationSeverity.INFO
                )
            )
        }

        if (analysis.emptyFolders.isNotEmpty()) {
            recs.add(
                CleanupRecommendation(
                    id = "empty_folders",
                    title = "Clean ${analysis.emptyFolders.size} empty folder(s)",
                    subtitle = "Removes leftover empty directories safely (skips Android/data, Android/obb, and Trash).",
                    estimatedBytes = 0L,
                    actionType = CleanupActionType.CLEAN_EMPTY_FOLDERS,
                    actionLabel = "Clean",
                    severity = RecommendationSeverity.INFO
                )
            )
        }

        return recs.sortedWith(
            compareByDescending<CleanupRecommendation> { it.severity.ordinal }
                .thenByDescending { it.estimatedBytes }
        )
    }

    /** Returns signed byte delta (positive = grew, negative = freed) or null if no prior scan. */
    fun computeStorageDeltaBytes(currentBytes: Long, previousBytes: Long?): Long? {
        if (previousBytes == null) return null
        return currentBytes - previousBytes
    }

    /** Exports an RFC-4180 compliant CSV report compatible with Phase 4's CsvViewerDialog. */
    fun exportCsv(analysis: StorageAnalysis): String {
        val sb = StringBuilder()
        sb.append("Section,Name,PathOrDetail,Count,Bytes,SharePct\n")
        val total = analysis.totalScannedBytes.coerceAtLeast(1L).toDouble()
        for (c in analysis.categories) {
            val pct = String.format(Locale.US, "%.1f", (c.bytes * 100.0) / total)
            sb.append("Category,${csvCell(c.label)},,${c.count},${c.bytes},$pct\n")
        }
        for (f in analysis.folders) {
            val pct = String.format(Locale.US, "%.1f", (f.bytes * 100.0) / total)
            sb.append("Folder,${csvCell(f.name)},${csvCell(f.path)},${f.fileCount},${f.bytes},$pct\n")
        }
        for (lf in analysis.largestFiles) {
            val pct = String.format(Locale.US, "%.1f", (lf.size * 100.0) / total)
            sb.append("LargeFile,${csvCell(lf.name)},${csvCell(lf.path)},1,${lf.size},$pct\n")
        }
        for (dup in analysis.duplicates) {
            val reclaim = dup.sizeEach * (dup.files.size - 1).coerceAtLeast(0)
            sb.append("Duplicate,${csvCell(dup.hash.take(12))},${csvCell(dup.files.firstOrNull()?.name.orEmpty())},${dup.files.size},$reclaim,\n")
        }
        for (rec in analysis.recommendations) {
            sb.append("Recommendation,${csvCell(rec.title)},${csvCell(rec.subtitle)},1,${rec.estimatedBytes},\n")
        }
        return sb.toString()
    }

    /** Exports a strict JSON report validated by Phase 4's DocumentParsers.formatJson. */
    fun exportJson(analysis: StorageAnalysis): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"rootPath\": ${jsonStr(analysis.rootPath)},\n")
        sb.append("  \"scannedAt\": ${jsonStr(sdf.format(Date(analysis.scannedAt)))},\n")
        sb.append("  \"durationMs\": ${analysis.durationMs},\n")
        sb.append("  \"totalScannedBytes\": ${analysis.totalScannedBytes},\n")
        sb.append("  \"totalFiles\": ${analysis.totalFiles},\n")
        sb.append("  \"duplicateGroups\": ${analysis.duplicates.size},\n")
        sb.append("  \"reclaimableDuplicateBytes\": ${analysis.reclaimableDuplicateBytes},\n")
        sb.append("  \"emptyFolderCount\": ${analysis.emptyFolders.size},\n")

        sb.append("  \"categories\": [\n")
        analysis.categories.forEachIndexed { idx, c ->
            val comma = if (idx < analysis.categories.lastIndex) "," else ""
            sb.append("    {\"label\": ${jsonStr(c.label)}, \"count\": ${c.count}, \"bytes\": ${c.bytes}}$comma\n")
        }
        sb.append("  ],\n")

        sb.append("  \"topFolders\": [\n")
        analysis.folders.forEachIndexed { idx, f ->
            val comma = if (idx < analysis.folders.lastIndex) "," else ""
            sb.append("    {\"name\": ${jsonStr(f.name)}, \"path\": ${jsonStr(f.path)}, \"fileCount\": ${f.fileCount}, \"bytes\": ${f.bytes}}$comma\n")
        }
        sb.append("  ],\n")

        sb.append("  \"largestFiles\": [\n")
        analysis.largestFiles.forEachIndexed { idx, lf ->
            val comma = if (idx < analysis.largestFiles.lastIndex) "," else ""
            sb.append("    {\"name\": ${jsonStr(lf.name)}, \"path\": ${jsonStr(lf.path)}, \"bytes\": ${lf.size}}$comma\n")
        }
        sb.append("  ],\n")

        sb.append("  \"recommendations\": [\n")
        analysis.recommendations.forEachIndexed { idx, r ->
            val comma = if (idx < analysis.recommendations.lastIndex) "," else ""
            sb.append("    {\"id\": ${jsonStr(r.id)}, \"title\": ${jsonStr(r.title)}, \"severity\": ${jsonStr(r.severity.name)}, \"estimatedBytes\": ${r.estimatedBytes}}$comma\n")
        }
        sb.append("  ]\n")
        sb.append("}\n")
        return sb.toString()
    }

    /** Formats a human-readable size string without Android framework calls (JVM-test friendly). */
    fun formatDeltaCompact(deltaBytes: Long): String {
        val abs = kotlin.math.abs(deltaBytes)
        val sign = if (deltaBytes > 0L) "+" else if (deltaBytes < 0L) "-" else ""
        return when {
            abs >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%s%.2f GB", sign, abs / (1024.0 * 1024.0 * 1024.0))
            abs >= 1024L * 1024L -> String.format(Locale.US, "%s%.1f MB", sign, abs / (1024.0 * 1024.0))
            abs >= 1024L -> String.format(Locale.US, "%s%.1f KB", sign, abs / 1024.0)
            else -> "$sign$abs B"
        }
    }

    /** Helper extracting direct child folder bucket name under rootPath. */
    fun topLevelFolderName(rootPath: String, filePath: String): String {
        val normRoot = rootPath.trimEnd('/', '\\')
        val rel = if (filePath.startsWith(normRoot)) {
            filePath.removePrefix(normRoot).trimStart('/', '\\')
        } else {
            return "(Other)"
        }
        val sepIdx = rel.indexOfAny(charArrayOf('/', '\\'))
        return if (sepIdx <= 0) "(Root files)" else rel.substring(0, sepIdx)
    }

    private fun csvCell(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return if (escaped.contains(',') || escaped.contains('"') || escaped.contains('\n') || escaped.contains('\r')) {
            "\"$escaped\""
        } else escaped
    }

    private fun jsonStr(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '"' -> out.append("\\\"")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) {
                    out.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        out.append('"')
        return out.toString()
    }
}
