package com.omnivault.explorer.core

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.omnivault.explorer.shizuku.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class StorageRepository(
    private val context: Context,
    private val shizukuBridge: ShizukuBridge
) {

    fun getPrimaryStoragePath(): String = Environment.getExternalStorageDirectory().absolutePath

    fun getStorageVolumes(): List<StorageVolumeInfo> {
        val volumes = mutableListOf<StorageVolumeInfo>()
        val primary = Environment.getExternalStorageDirectory()
        val (pTotal, pFree) = getStatFs(primary.absolutePath)
        volumes.add(
            StorageVolumeInfo(
                label = "Internal Storage",
                path = primary.absolutePath,
                totalBytes = pTotal,
                freeBytes = pFree,
                isPrimary = true,
                isRemovable = false
            )
        )
        try {
            val externalDirs = context.getExternalFilesDirs(null)
            for (dir in externalDirs) {
                if (dir == null) continue
                val path = dir.absolutePath
                val androidIdx = path.indexOf("/Android/")
                if (androidIdx <= 0) continue
                val rootPath = path.substring(0, androidIdx)
                if (rootPath == primary.absolutePath) continue
                val (total, free) = getStatFs(rootPath)
                if (total > 0) {
                    val label = File(rootPath).name.ifBlank { "SD / USB Storage" }
                    volumes.add(
                        StorageVolumeInfo(
                            label = "External ($label)",
                            path = rootPath,
                            totalBytes = total,
                            freeBytes = free,
                            isPrimary = false,
                            isRemovable = true
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return volumes
    }

    private fun getStatFs(path: String): Pair<Long, Long> {
        return try {
            val stat = StatFs(path)
            stat.totalBytes to stat.availableBytes
        } catch (_: Throwable) {
            0L to 0L
        }
    }

    suspend fun listDirectory(
        path: String,
        showHidden: Boolean,
        sortMode: SortMode = SortMode.NAME,
        ascending: Boolean = true
    ): DirectoryListingResult = withContext(Dispatchers.IO) {
        val isRestricted = FileUtils.isRestrictedAndroidDataPath(path)
        val isRootPath = FileUtils.isRootSystemPath(path)

        // 1. Prefer Shizuku for Android/data & Android/obb (works on Android 11-17 via Developer Options)
        if (isRestricted && shizukuBridge.isConnected()) {
            val svc = shizukuBridge.getService()
            if (svc != null) {
                val raw = try {
                    svc.listDirectory(path, showHidden)
                } catch (_: Throwable) {
                    null
                }
                if (raw != null && raw.isNotEmpty()) {
                    val entries = parseShizukuLines(raw, FileSource.SHIZUKU)
                    return@withContext DirectoryListingResult(
                        entries = sortEntries(entries, sortMode, ascending),
                        source = FileSource.SHIZUKU
                    )
                }
                // Empty list could mean genuinely empty OR OS-blocked on strict Android 16/17 build
                val exists = try {
                    svc.exists(path)
                } catch (_: Throwable) {
                    false
                }
                if (exists) {
                    return@withContext DirectoryListingResult(
                        entries = emptyList(),
                        source = FileSource.SHIZUKU,
                        restrictedReason = null
                    )
                }
            }
        }

        // 2. Standard filesystem listing
        val dir = File(path)
        val files = try {
            dir.listFiles()
        } catch (_: Throwable) {
            null
        }

        if (files != null && !(isRestricted && files.isEmpty() && !shizukuBridge.isConnected())) {
            val entries = files.mapNotNull { f ->
                val hidden = f.name.startsWith(".") || f.isHidden
                if (!showHidden && hidden) return@mapNotNull null
                FileEntry(
                    name = f.name,
                    path = f.absolutePath,
                    isDirectory = f.isDirectory,
                    size = if (f.isFile) f.length() else 0L,
                    lastModified = f.lastModified(),
                    isHidden = hidden,
                    canRead = f.canRead(),
                    canWrite = f.canWrite(),
                    source = FileSource.LOCAL,
                    childCount = if (f.isDirectory) try {
                        f.list()?.size
                    } catch (_: Throwable) {
                        null
                    } else null
                )
            }
            return@withContext DirectoryListingResult(
                entries = sortEntries(entries, sortMode, ascending),
                source = FileSource.LOCAL
            )
        }

        // 3. Optional Root read-only check if user happens to be rooted
        if (isRootPath && isRootAvailable()) {
            val rootEntries = listViaSu(path, showHidden)
            if (rootEntries != null) {
                return@withContext DirectoryListingResult(
                    entries = sortEntries(rootEntries, sortMode, ascending),
                    source = FileSource.ROOT
                )
            }
        }

        // 4. Explain clearly why Android blocked this path
        val reason = when {
            isRestricted && !shizukuBridge.isConnected() ->
                "Android restricts direct access to Android/data & Android/obb. Turn on Developer Options -> Wireless Debugging and start Shizuku to unlock it without root."
            isRootPath ->
                "System path '$path' requires root (su). Not even Developer Options / Shizuku can read private /data/data or /system partitions on stock Android."
            else ->
                "Permission denied. Grant 'All Files Access' in the Access tab."
        }
        DirectoryListingResult(
            entries = emptyList(),
            source = FileSource.LOCAL,
            restrictedReason = reason,
            needsShizukuPrompt = isRestricted && !shizukuBridge.isConnected()
        )
    }

    private fun parseShizukuLines(lines: List<String>, source: FileSource): List<FileEntry> {
        return lines.mapNotNull { line ->
            val parts = line.split('|', limit = 8)
            if (parts.size < 8) return@mapNotNull null
            FileEntry(
                isDirectory = parts[0] == "1",
                size = parts[1].toLongOrNull() ?: 0L,
                lastModified = parts[2].toLongOrNull() ?: 0L,
                isHidden = parts[3] == "1",
                canRead = parts[4] == "1",
                canWrite = parts[5] == "1",
                name = parts[6].replace('\u00A6', '|'),
                path = parts[7].replace('\u00A6', '|'),
                source = source
            )
        }
    }

    fun sortEntries(entries: List<FileEntry>, mode: SortMode, ascending: Boolean): List<FileEntry> {
        val comparator = Comparator<FileEntry> { a, b ->
            // Always keep folders before files
            if (a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (mode) {
                SortMode.NAME -> a.name.lowercase().compareTo(b.name.lowercase())
                SortMode.SIZE -> a.size.compareTo(b.size)
                SortMode.DATE -> a.lastModified.compareTo(b.lastModified)
                SortMode.TYPE -> FileUtils.getExtension(a.name).compareTo(FileUtils.getExtension(b.name))
                    .let { if (it == 0) a.name.lowercase().compareTo(b.name.lowercase()) else it }
            }
            if (ascending) cmp else -cmp
        }
        return entries.sortedWith(comparator)
    }

    suspend fun createFolder(parentPath: String, name: String): Boolean = withContext(Dispatchers.IO) {
        val target = "$parentPath/$name"
        if (FileUtils.isRestrictedAndroidDataPath(target) && shizukuBridge.isConnected()) {
            shizukuBridge.getService()?.mkdirs(target) == true
        } else {
            val f = File(parentPath, name)
            f.exists() || f.mkdirs()
        }
    }

    suspend fun createFile(parentPath: String, name: String): Boolean = withContext(Dispatchers.IO) {
        val target = "$parentPath/$name"
        if (FileUtils.isRestrictedAndroidDataPath(target) && shizukuBridge.isConnected()) {
            shizukuBridge.getService()?.createNewFile(target) == true
        } else {
            try {
                File(parentPath, name).createNewFile()
            } catch (_: Throwable) {
                false
            }
        }
    }

    suspend fun rename(entry: FileEntry, newName: String): Boolean = withContext(Dispatchers.IO) {
        val parent = File(entry.path).parent ?: return@withContext false
        val newPath = "$parent/$newName"
        if (entry.source == FileSource.SHIZUKU && shizukuBridge.isConnected()) {
            shizukuBridge.getService()?.rename(entry.path, newPath) == true
        } else {
            File(entry.path).renameTo(File(newPath))
        }
    }

    suspend fun deletePermanently(entry: FileEntry): Boolean = deleteWithDetail(entry).first

    suspend fun deleteWithDetail(entry: FileEntry): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (entry.source == FileSource.SHIZUKU || FileUtils.isRestrictedAndroidDataPath(entry.path)) {
            var shizukuErr = "Shizuku not connected"
            if (shizukuBridge.isConnected()) {
                val (ok, err) = shizukuBridge.deleteWithDetail(entry.path)
                if (ok) return@withContext true to "OK"
                shizukuErr = err
            }
            // Fallback to root (su) including /data/media/0/ direct path if rooted!
            if (isRootAvailable()) {
                val esc = entry.path.replace("'", "'\\''")
                val dataMediaPath = if (entry.path.startsWith("/storage/emulated/0/")) {
                    "/data/media/0/" + entry.path.removePrefix("/storage/emulated/0/")
                } else null
                val dmEsc = dataMediaPath?.replace("'", "'\\''")
                val rootCmd = buildString {
                    append("rm -rf -- '$esc' 2>&1")
                    if (dmEsc != null) append("; rm -rf -- '$dmEsc' 2>&1")
                }
                try {
                    val proc = ProcessBuilder("su", "-c", rootCmd).redirectErrorStream(true).start()
                    val out = proc.inputStream.bufferedReader().readText().trim()
                    val code = proc.waitFor()
                    if (code == 0 || !File(entry.path).exists()) return@withContext true to "OK"
                    return@withContext false to "Shizuku: $shizukuErr\nRoot: $out"
                } catch (_: Throwable) {
                }
            }
            return@withContext false to shizukuErr
        }
        if (entry.source == FileSource.ROOT || (FileUtils.isRootSystemPath(entry.path) && isRootAvailable())) {
            val escaped = entry.path.replace("'", "'\\''")
            val mountPt = when {
                entry.path.startsWith("/system_ext") -> "/system_ext"
                entry.path.startsWith("/product") -> "/product"
                entry.path.startsWith("/vendor") -> "/vendor"
                entry.path.startsWith("/odm") -> "/odm"
                entry.path.startsWith("/system") -> "/system"
                else -> "/"
            }
            return@withContext try {
                val cmd = "mount -o rw,remount '$mountPt' 2>/dev/null || mount -o rw,remount / 2>/dev/null; rm -rf -- '$escaped' 2>&1"
                val proc = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
                val out = proc.inputStream.bufferedReader().readText().trim()
                val code = proc.waitFor()
                if (code == 0 || !File(entry.path).exists()) true to "OK"
                else false to out.ifBlank { "Root delete denied (read-only partition?)" }
            } catch (t: Throwable) {
                false to (t.message ?: "Root delete failed")
            }
        }
        return@withContext try {
            val f = File(entry.path)
            if (!f.exists()) return@withContext true to "OK"
            val ok = f.deleteRecursively()
            if (ok || !f.exists()) true to "OK" else false to "Permission denied by Android"
        } catch (t: Throwable) {
            false to (t.message ?: "Delete failed")
        }
    }

    /** Reclaims disk space by truncating a file to 0 bytes when an OEM ROM blocks unlink() inside Android/data. */
    suspend fun truncateFileToZero(entry: FileEntry): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val esc = entry.path.replace("'", "'\\''")
        if (shizukuBridge.isConnected()) {
            val (code, out) = shizukuBridge.execCommand(": > '$esc' 2>&1 || truncate -s 0 '$esc' 2>&1")
            if (code == 0) return@withContext true to "Truncated ${entry.name} to 0 B (space reclaimed!)"
            if (isRootAvailable()) {
                val proc = runCatching {
                    ProcessBuilder("su", "-c", ": > '$esc' 2>&1 || truncate -s 0 '$esc' 2>&1").redirectErrorStream(true).start()
                }.getOrNull()
                if (proc != null) {
                    val rOut = proc.inputStream.bufferedReader().readText().trim()
                    if (proc.waitFor() == 0) return@withContext true to "Truncated ${entry.name} to 0 B via Root!"
                    return@withContext false to "Shizuku: $out\nRoot: $rOut"
                }
            }
            return@withContext false to out.ifBlank { "Could not truncate file" }
        }
        return@withContext try {
            java.io.RandomAccessFile(entry.path, "rw").use { it.setLength(0L) }
            true to "Truncated ${entry.name} to 0 B"
        } catch (t: Throwable) {
            false to (t.message ?: "Truncate failed")
        }
    }

    suspend fun getPathStats(entry: FileEntry): FolderStats = withContext(Dispatchers.IO) {
        if (entry.source == FileSource.SHIZUKU || FileUtils.isRestrictedAndroidDataPath(entry.path)) {
            val raw = shizukuBridge.getPathStats(entry.path)
            if (raw != null) {
                val p = raw.split('|')
                if (p.size >= 4) {
                    return@withContext FolderStats(
                        path = entry.path,
                        totalBytes = p[0].toLongOrNull() ?: 0L,
                        fileCount = p[1].toIntOrNull() ?: 0,
                        folderCount = p[2].toIntOrNull() ?: 0,
                        permissions = p[3]
                    )
                }
            }
        }
        val target = File(entry.path)
        var bytes = 0L
        var files = 0
        var dirs = 0
        if (target.isFile) {
            bytes = target.length()
            files = 1
        } else if (target.exists()) {
            val q = ArrayDeque<File>()
            q.add(target)
            var visited = 0
            while (q.isNotEmpty() && visited < 15_000) {
                val cur = q.removeFirst()
                visited++
                val kids = try { cur.listFiles() } catch (_: Throwable) { null } ?: continue
                for (k in kids) {
                    if (k.isDirectory) {
                        dirs++
                        q.add(k)
                    } else {
                        files++
                        bytes += k.length()
                    }
                }
            }
        }
        val perms = buildString {
            append(if (target.isDirectory) 'd' else '-')
            append(if (target.canRead()) 'r' else '-')
            append(if (target.canWrite()) 'w' else '-')
            append(if (target.canExecute()) 'x' else '-')
        }
        FolderStats(entry.path, bytes, files, dirs, perms)
    }

    suspend fun copyEntry(entry: FileEntry, destDir: String): Boolean = withContext(Dispatchers.IO) {
        val destPath = uniqueDestPath(destDir, entry.name)
        val srcRestricted = entry.source == FileSource.SHIZUKU || FileUtils.isRestrictedAndroidDataPath(entry.path)
        val dstRestricted = FileUtils.isRestrictedAndroidDataPath(destPath)

        return@withContext when {
            (srcRestricted || dstRestricted) && shizukuBridge.isConnected() -> {
                val svc = shizukuBridge.getService() ?: return@withContext false
                if (svc.copyPath(entry.path, destPath)) return@withContext true
                if (!entry.isDirectory && srcRestricted && !dstRestricted) {
                    shizukuBridge.copyOutToLocal(entry.path, File(destPath))
                } else if (!entry.isDirectory && !srcRestricted && dstRestricted) {
                    shizukuBridge.copyLocalToRemote(File(entry.path), destPath)
                } else if (entry.isDirectory && srcRestricted && !dstRestricted) {
                    shizukuBridge.copyOutDirToLocal(entry.path, File(destPath))
                } else if (entry.isDirectory && !srcRestricted && dstRestricted) {
                    shizukuBridge.copyLocalDirToRemote(File(entry.path), destPath)
                } else false
            }
            else -> {
                try {
                    val src = File(entry.path)
                    val dst = File(destPath)
                    if (src.isDirectory) {
                        src.copyRecursively(dst, overwrite = true)
                    } else {
                        FileInputStream(src).use { input ->
                            FileOutputStream(dst).use { out ->
                                input.copyTo(out, 64 * 1024)
                            }
                        }
                        true
                    }
                } catch (_: Throwable) {
                    false
                }
            }
        }
    }

    suspend fun moveEntry(entry: FileEntry, destDir: String): Boolean = withContext(Dispatchers.IO) {
        val destPath = uniqueDestPath(destDir, entry.name)
        val srcRestricted = entry.source == FileSource.SHIZUKU || FileUtils.isRestrictedAndroidDataPath(entry.path)
        val dstRestricted = FileUtils.isRestrictedAndroidDataPath(destPath)
        if (!srcRestricted && !dstRestricted) {
            val src = File(entry.path)
            val dst = File(destPath)
            if (src.renameTo(dst)) return@withContext true
        }
        if (copyEntry(entry, destDir)) {
            return@withContext deletePermanently(entry)
        }
        false
    }

    suspend fun searchFiles(
        rootPath: String,
        query: String,
        includeHidden: Boolean,
        maxResults: Int = 150
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@withContext emptyList()
        if (FileUtils.isRestrictedAndroidDataPath(rootPath) && shizukuBridge.isConnected()) {
            return@withContext shizukuBridge.searchRecursive(rootPath, q, includeHidden, maxResults)
        }
        val results = mutableListOf<FileEntry>()
        val root = File(rootPath)
        val queue = ArrayDeque<File>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && results.size < maxResults && visited < 20_000) {
            val dir = queue.removeFirst()
            visited++
            val children = try {
                dir.listFiles()
            } catch (_: Throwable) {
                null
            } ?: continue
            for (f in children) {
                val hidden = f.name.startsWith(".") || f.isHidden
                if (!includeHidden && hidden) continue
                if (f.name.lowercase().contains(q)) {
                    results.add(
                        FileEntry(
                            name = f.name,
                            path = f.absolutePath,
                            isDirectory = f.isDirectory,
                            size = if (f.isFile) f.length() else 0L,
                            lastModified = f.lastModified(),
                            isHidden = hidden,
                            source = FileSource.LOCAL
                        )
                    )
                    if (results.size >= maxResults) break
                }
                if (f.isDirectory && !f.absolutePath.contains("/Android/data") && !f.absolutePath.contains("/Android/obb")) {
                    queue.add(f)
                }
            }
        }
        results
    }

    fun uniqueDestPath(destDir: String, originalName: String): String {
        val candidate = File(destDir, originalName)
        if (!candidate.exists()) return candidate.absolutePath
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var i = 1
        while (true) {
            val next = File(destDir, "${base}_($i)$ext")
            if (!next.exists()) return next.absolutePath
            i++
        }
    }

    fun isRootAvailable(): Boolean {
        val paths = arrayOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/vendor/bin/su",
            "/data/local/bin/su"
        )
        return paths.any { File(it).exists() }
    }

    private fun listViaSu(path: String, showHidden: Boolean): List<FileEntry>? {
        return try {
            val flag = if (showHidden) "-la" else "-l"
            val escaped = path.replace("'", "'\\''")
            val proc = ProcessBuilder("su", "-c", "ls $flag '$escaped'").start()
            val output = proc.inputStream.bufferedReader().readLines()
            val code = proc.waitFor()
            if (code != 0) return null
            output.mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size < 6) return@mapNotNull null
                val perms = parts[0]
                if (!perms.startsWith("d") && !perms.startsWith("-") && !perms.startsWith("l")) return@mapNotNull null
                val name = parts.last().substringBefore(" ->")
                if (name == "." || name == "..") return@mapNotNull null
                val size = parts.getOrNull(4)?.toLongOrNull() ?: 0L
                FileEntry(
                    name = name,
                    path = if (path == "/") "/$name" else "$path/$name",
                    isDirectory = perms.startsWith("d"),
                    size = size,
                    lastModified = 0L,
                    isHidden = name.startsWith("."),
                    canRead = true,
                    canWrite = true,
                    source = FileSource.ROOT
                )
            }
        } catch (_: Throwable) {
            null
        }
    }
}
