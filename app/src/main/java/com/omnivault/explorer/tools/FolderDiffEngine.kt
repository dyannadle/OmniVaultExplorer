package com.omnivault.explorer.tools

import java.io.File

enum class DiffStatus(val label: String) {
    IDENTICAL("Same"),
    MODIFIED("Modified"),
    ONLY_LEFT("Only Left"),
    ONLY_RIGHT("Only Right")
}

data class FolderDiffEntry(
    val relativePath: String,
    val status: DiffStatus,
    val leftFile: File?,
    val rightFile: File?,
    val leftSize: Long,
    val rightSize: Long
)

data class FolderDiffReport(
    val leftRoot: File,
    val rightRoot: File,
    val entries: List<FolderDiffEntry>,
    val identicalCount: Int,
    val modifiedCount: Int,
    val onlyLeftCount: Int,
    val onlyRightCount: Int
)

/**
 * Pure-Kotlin Folder Diff / Compare engine (zero Android framework deps, JVM-testable).
 */
object FolderDiffEngine {

    fun compare(
        leftDir: File,
        rightDir: File,
        useSha256: Boolean = false,
        maxFiles: Int = 2_000
    ): FolderDiffReport {
        val leftMap = collectFiles(leftDir, maxFiles)
        val rightMap = collectFiles(rightDir, maxFiles)
        val allKeys = (leftMap.keys + rightMap.keys).sorted()

        val entries = mutableListOf<FolderDiffEntry>()
        var same = 0
        var mod = 0
        var onlyL = 0
        var onlyR = 0

        for (rel in allKeys) {
            val l = leftMap[rel]
            val r = rightMap[rel]
            val status = when {
                l != null && r == null -> { onlyL++; DiffStatus.ONLY_LEFT }
                l == null && r != null -> { onlyR++; DiffStatus.ONLY_RIGHT }
                l != null && r != null -> {
                    val equal = if (l.length() != r.length()) {
                        false
                    } else if (useSha256) {
                        val hL = runCatching { BackupManifestManager.computeSha256(l) }.getOrNull()
                        val hR = runCatching { BackupManifestManager.computeSha256(r) }.getOrNull()
                        hL != null && hL == hR
                    } else {
                        true
                    }
                    if (equal) { same++; DiffStatus.IDENTICAL } else { mod++; DiffStatus.MODIFIED }
                }
                else -> continue
            }
            entries.add(
                FolderDiffEntry(
                    relativePath = rel,
                    status = status,
                    leftFile = l,
                    rightFile = r,
                    leftSize = l?.length() ?: -1L,
                    rightSize = r?.length() ?: -1L
                )
            )
        }
        return FolderDiffReport(
            leftRoot = leftDir,
            rightRoot = rightDir,
            entries = entries,
            identicalCount = same,
            modifiedCount = mod,
            onlyLeftCount = onlyL,
            onlyRightCount = onlyR
        )
    }

    fun copyToSide(entry: FolderDiffEntry, leftToRight: Boolean, leftRoot: File, rightRoot: File): Result<File> = runCatching {
        val src = (if (leftToRight) entry.leftFile else entry.rightFile) ?: error("Source missing")
        val targetRoot = if (leftToRight) rightRoot else leftRoot
        val dst = BackupManifestManager.safeResolve(targetRoot, entry.relativePath) ?: error("Unsafe path")
        dst.parentFile?.mkdirs()
        val tmp = File(dst.parentFile, "${dst.name}.ovtmp")
        src.copyTo(tmp, overwrite = true)
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            tmp.copyTo(dst, overwrite = true)
            tmp.delete()
        }
        dst.setLastModified(src.lastModified())
        dst
    }

    private fun collectFiles(dir: File, maxFiles: Int): Map<String, File> {
        if (!dir.exists() || !dir.isDirectory) return emptyMap()
        val map = linkedMapOf<String, File>()
        dir.walkTopDown()
            .filter { it.isFile && !it.absolutePath.contains(".omnivault_trash") && !it.name.endsWith(".ovtmp") }
            .take(maxFiles)
            .forEach { f ->
                val rel = f.relativeTo(dir).path.replace('\\', '/')
                map[rel] = f
            }
        return map
    }
}
