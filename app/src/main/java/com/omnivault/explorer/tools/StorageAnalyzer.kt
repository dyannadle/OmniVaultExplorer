package com.omnivault.explorer.tools

import android.os.Environment
import com.omnivault.explorer.core.CategoryBreakdown
import com.omnivault.explorer.core.DuplicateGroup
import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileSource
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.StorageAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object StorageAnalyzer {

    suspend fun analyze(rootPath: String = Environment.getExternalStorageDirectory().absolutePath): StorageAnalysis =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            var videoBytes = 0L; var videoCount = 0
            var imageBytes = 0L; var imageCount = 0
            var audioBytes = 0L; var audioCount = 0
            var docBytes = 0L; var docCount = 0
            var archiveBytes = 0L; var archiveCount = 0
            var apkBytes = 0L; var apkCount = 0
            var hiddenBytes = 0L; var hiddenCount = 0
            var otherBytes = 0L; var otherCount = 0

            val allFiles = mutableListOf<FileEntry>()
            val bySize = mutableMapOf<Long, MutableList<FileEntry>>()
            val folderTotals = mutableMapOf<String, Pair<Long, Int>>() // name -> (bytes, count)
            val emptyFolders = mutableListOf<String>()

            val root = File(rootPath)
            val normRoot = root.absolutePath.trimEnd('/', '\\')
            val queue = ArrayDeque<File>()
            queue.add(root)
            var visitedDirs = 0
            while (queue.isNotEmpty() && visitedDirs < 12_000 && allFiles.size < 40_000) {
                val dir = queue.removeFirst()
                visitedDirs++
                val children = try {
                    dir.listFiles()
                } catch (_: Throwable) {
                    null
                } ?: continue
                if (children.isEmpty() && dir.absolutePath != root.absolutePath) {
                    val abs = dir.absolutePath
                    if (!abs.contains("/Android/data") && !abs.contains("/Android/obb") &&
                        !abs.contains(".omnivault_trash") && !dir.name.startsWith(".")
                    ) {
                        emptyFolders.add(abs)
                    }
                    continue
                }
                for (f in children) {
                    val abs = f.absolutePath
                    if (f.isDirectory) {
                        if (!abs.contains("/Android/data") && !abs.contains("/Android/obb") && !abs.contains(".omnivault_trash")) {
                            queue.add(f)
                        }
                        continue
                    }
                    val len = f.length()
                    val isHidden = f.name.startsWith(".") || abs.contains("/.")
                    val entry = FileEntry(
                        name = f.name,
                        path = abs,
                        isDirectory = false,
                        size = len,
                        lastModified = f.lastModified(),
                        isHidden = isHidden,
                        source = FileSource.LOCAL
                    )
                    allFiles.add(entry)
                    val topFolder = StorageIntelligence.topLevelFolderName(normRoot, abs)
                    val prev = folderTotals[topFolder] ?: (0L to 0)
                    folderTotals[topFolder] = (prev.first + len) to (prev.second + 1)

                    val ext = FileUtils.getExtension(f.name)
                    when {
                        isHidden -> { hiddenBytes += len; hiddenCount++ }
                        FileUtils.isVideo(f.name) -> { videoBytes += len; videoCount++ }
                        FileUtils.isImage(f.name) -> { imageBytes += len; imageCount++ }
                        FileUtils.isAudio(f.name) -> { audioBytes += len; audioCount++ }
                        ext == "apk" -> { apkBytes += len; apkCount++ }
                        ext in setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz") -> { archiveBytes += len; archiveCount++ }
                        ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml") -> { docBytes += len; docCount++ }
                        else -> { otherBytes += len; otherCount++ }
                    }
                    // Candidate for duplicate detection (>= 64 KB)
                    if (len >= 64 * 1024L) {
                        bySize.getOrPut(len) { mutableListOf() }.add(entry)
                    }
                }
            }

            // Duplicate detection: group by exact size, then partial hash (first 64KB), then full SHA-256
            val duplicates = mutableListOf<DuplicateGroup>()
            val sameSizeGroups = bySize.filterValues { it.size >= 2 }
                .entries.sortedByDescending { it.key * it.value.size }
                .take(80)

            for ((size, group) in sameSizeGroups) {
                val partialMap = mutableMapOf<String, MutableList<FileEntry>>()
                for (entry in group) {
                    val f = File(entry.path)
                    if (!f.exists()) continue
                    val pHash = try {
                        FileUtils.computeDigest(f, "SHA-256", maxBytes = 64 * 1024L)
                    } catch (_: Throwable) {
                        continue
                    }
                    partialMap.getOrPut(pHash) { mutableListOf() }.add(entry)
                }
                for ((_, pGroup) in partialMap) {
                    if (pGroup.size < 2) continue
                    val fullMap = mutableMapOf<String, MutableList<FileEntry>>()
                    for (entry in pGroup) {
                        val f = File(entry.path)
                        val fHash = try {
                            FileUtils.computeDigest(f, "SHA-256")
                        } catch (_: Throwable) {
                            continue
                        }
                        fullMap.getOrPut(fHash) { mutableListOf() }.add(entry)
                    }
                    for ((hash, dupFiles) in fullMap) {
                        if (dupFiles.size >= 2) {
                            duplicates.add(DuplicateGroup(hash = hash, sizeEach = size, files = dupFiles))
                        }
                    }
                }
            }

            val categories = listOf(
                CategoryBreakdown("Videos", videoBytes, videoCount, 0xFF38BDF8),
                CategoryBreakdown("Images", imageBytes, imageCount, 0xFF34D399),
                CategoryBreakdown("Audio", audioBytes, audioCount, 0xFFA78BFA),
                CategoryBreakdown("Documents", docBytes, docCount, 0xFFFBBF24),
                CategoryBreakdown("Archives", archiveBytes, archiveCount, 0xFFFB923C),
                CategoryBreakdown("APKs", apkBytes, apkCount, 0xFFF472B6),
                CategoryBreakdown("Hidden", hiddenBytes, hiddenCount, 0xFFFB7185),
                CategoryBreakdown("Other", otherBytes, otherCount, 0xFF94A3B8)
            ).filter { it.bytes > 0 || it.count > 0 }.sortedByDescending { it.bytes }

            val folders = folderTotals.entries
                .sortedByDescending { it.value.first }
                .take(12)
                .mapIndexed { idx, (name, pair) ->
                    val folderPath = if (name == "(Root files)" || name == "(Other)") normRoot else "$normRoot/$name"
                    FolderUsage(
                        name = name,
                        path = folderPath,
                        bytes = pair.first,
                        fileCount = pair.second,
                        colorHex = StorageIntelligence.FOLDER_PALETTE[idx % StorageIntelligence.FOLDER_PALETTE.size]
                    )
                }

            val sortedDups = duplicates.sortedByDescending { it.sizeEach * (it.files.size - 1) }
            val reclaimableBytes = sortedDups.sumOf { it.sizeEach * (it.files.size - 1).coerceAtLeast(0) }
            val totalBytes = allFiles.sumOf { it.size }
            val largest = allFiles.sortedByDescending { it.size }.take(40)
            val nowMs = System.currentTimeMillis()
            val baseAnalysis = StorageAnalysis(
                totalScannedBytes = totalBytes,
                totalFiles = allFiles.size,
                categories = categories,
                largestFiles = largest,
                duplicates = sortedDups,
                scannedAt = nowMs,
                folders = folders,
                emptyFolders = emptyFolders.sorted(),
                reclaimableDuplicateBytes = reclaimableBytes,
                durationMs = (nowMs - startMs).coerceAtLeast(0L),
                rootPath = normRoot
            )
            baseAnalysis.copy(
                recommendations = StorageIntelligence.buildCleanupRecommendations(baseAnalysis, nowMs)
            )
        }

    /** Finds and removes empty directories in shared storage (skips Android/, hidden system dirs, and Recycle Bin). */
    suspend fun cleanEmptyFolders(rootPath: String = Environment.getExternalStorageDirectory().absolutePath): Int =
        withContext(Dispatchers.IO) {
            val root = File(rootPath)
            val dirs = mutableListOf<File>()
            val queue = ArrayDeque<File>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < 10_000) {
                val cur = queue.removeFirst()
                visited++
                val kids = try { cur.listFiles() } catch (_: Throwable) { null } ?: continue
                for (k in kids) {
                    if (k.isDirectory) {
                        val abs = k.absolutePath
                        if (!abs.contains("/Android/data") && !abs.contains("/Android/obb") && !abs.contains(".omnivault_trash") && !k.name.startsWith(".")) {
                            dirs.add(k)
                            queue.add(k)
                        }
                    }
                }
            }
            var removed = 0
            // Process deepest directories first so nested empty chains clean up in one pass
            for (d in dirs.sortedByDescending { it.absolutePath.length }) {
                val list = try { d.list() } catch (_: Throwable) { null }
                if (list != null && list.isEmpty()) {
                    if (runCatching { d.delete() }.getOrDefault(false)) removed++
                }
            }
            removed
        }

    /** Fast global Smart Library scan across all shared storage (Videos, Images, Audio, APKs, Large >100MB, Docs). */
    suspend fun scanSmartCategory(
        category: String,
        rootPath: String = Environment.getExternalStorageDirectory().absolutePath,
        maxResults: Int = 250
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val results = mutableListOf<FileEntry>()
        val queue = ArrayDeque<File>()
        queue.add(File(rootPath))
        var visited = 0
        while (queue.isNotEmpty() && visited < 12_000 && results.size < maxResults * 2) {
            val dir = queue.removeFirst()
            visited++
            val kids = try { dir.listFiles() } catch (_: Throwable) { null } ?: continue
            for (f in kids) {
                val abs = f.absolutePath
                if (f.isDirectory) {
                    if (!abs.contains("/Android/data") && !abs.contains("/Android/obb") && !abs.contains(".omnivault_trash") && !abs.contains(".thumbnails")) {
                        queue.add(f)
                    }
                    continue
                }
                val match = when (category) {
                    "VIDEOS" -> FileUtils.isVideo(f.name)
                    "IMAGES" -> FileUtils.isImage(f.name)
                    "AUDIO" -> FileUtils.isAudio(f.name)
                    "APKS" -> FileUtils.isApk(f.name)
                    "DOCS" -> FileUtils.isDoc(f.name)
                    "ARCHIVES" -> FileUtils.isArchive(f.name)
                    "LARGE" -> f.length() >= 100L * 1024L * 1024L
                    else -> false
                }
                if (match) {
                    results.add(
                        FileEntry(
                            name = f.name,
                            path = abs,
                            isDirectory = false,
                            size = f.length(),
                            lastModified = f.lastModified(),
                            isHidden = f.name.startsWith("."),
                            source = FileSource.LOCAL
                        )
                    )
                }
            }
        }
        when (category) {
            "LARGE" -> results.sortedByDescending { it.size }.take(maxResults)
            else -> results.sortedByDescending { it.lastModified }.take(maxResults)
        }
    }
}
