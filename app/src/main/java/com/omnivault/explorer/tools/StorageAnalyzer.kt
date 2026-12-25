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

            val root = File(rootPath)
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
                    val ext = FileUtils.getExtension(f.name)
                    when {
                        isHidden -> { hiddenBytes += len; hiddenCount++ }
                        FileUtils.isVideo(f.name) -> { videoBytes += len; videoCount++ }
                        FileUtils.isImage(f.name) -> { imageBytes += len; imageCount++ }
                        FileUtils.isAudio(f.name) -> { audioBytes += len; audioCount++ }
                        ext == "apk" -> { apkBytes += len; apkCount++ }
                        ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz") -> { archiveBytes += len; archiveCount++ }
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

            val totalBytes = allFiles.sumOf { it.size }
            val largest = allFiles.sortedByDescending { it.size }.take(30)

            StorageAnalysis(
                totalScannedBytes = totalBytes,
                totalFiles = allFiles.size,
                categories = categories,
                largestFiles = largest,
                duplicates = duplicates.sortedByDescending { it.sizeEach * (it.files.size - 1) },
                scannedAt = System.currentTimeMillis()
            )
        }
}
