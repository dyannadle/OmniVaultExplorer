package com.omnivault.explorer.shizuku

import android.os.Process
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged ADB shell process (uid 2000) when the user enables
 * Developer Options -> Wireless Debugging -> Shizuku. Provides access to Android/data
 * and Android/obb without rooting the device.
 */
class ShizukuFileService : IShizukuFileService.Stub() {

    private fun encodeLine(file: File, hidden: Boolean): String {
        val safeName = file.name.replace("|", "\u00A6").replace("\n", " ")
        val safePath = file.absolutePath.replace("|", "\u00A6").replace("\n", " ")
        return buildString {
            append(if (file.isDirectory) "1" else "0").append('|')
            append(if (file.isFile) file.length() else 0L).append('|')
            append(file.lastModified()).append('|')
            append(if (hidden) "1" else "0").append('|')
            append(if (file.canRead()) "1" else "0").append('|')
            append(if (file.canWrite()) "1" else "0").append('|')
            append(safeName).append('|')
            append(safePath)
        }
    }

    override fun listDirectory(path: String, showHidden: Boolean): List<String> {
        val dir = File(path)
        val children = dir.listFiles() ?: return emptyList()
        val results = ArrayList<String>(children.size)
        for (file in children) {
            val hidden = file.name.startsWith(".") || file.isHidden
            if (!showHidden && hidden) continue
            results.add(encodeLine(file, hidden))
        }
        return results
    }

    override fun exists(path: String): Boolean = File(path).exists()

    override fun isDirectory(path: String): Boolean = File(path).isDirectory

    override fun mkdirs(path: String): Boolean {
        val f = File(path)
        return f.exists() || f.mkdirs() || shellExec("mkdir -p '${escapeShell(path)}'").first == 0
    }

    override fun createNewFile(path: String): Boolean {
        val f = File(path)
        f.parentFile?.mkdirs()
        return try {
            f.createNewFile()
        } catch (_: Throwable) {
            shellExec("touch '${escapeShell(path)}'").first == 0
        }
    }

    override fun deleteRecursively(path: String): Boolean {
        return deleteWithDetail(path) == "OK"
    }

    override fun deleteWithDetail(path: String): String {
        val target = File(path)
        if (!target.exists()) return "OK"

        // 1. Try Java File API first
        try {
            if (target.isFile && target.delete()) return "OK"
            if (target.isDirectory && target.deleteRecursively()) return "OK"
        } catch (_: Throwable) {
        }

        // 2. Fallback to shell rm -rf (handles special chars/timestamps/subdirs better on Android 13-17)
        val (code, output) = shellExec("rm -rf -- '${escapeShell(path)}'")
        if (!target.exists()) return "OK"
        if (code == 0 && !target.exists()) return "OK"

        val msg = output.trim().ifBlank { "OS denied deletion (exit $code)" }
        return msg
    }

    override fun rename(oldPath: String, newPath: String): Boolean {
        val src = File(oldPath)
        val dst = File(newPath)
        if (src.renameTo(dst)) return true
        val (code, _) = shellExec("mv -f -- '${escapeShell(oldPath)}' '${escapeShell(newPath)}'")
        return code == 0 && dst.exists()
    }

    override fun copyPath(srcPath: String, dstPath: String): Boolean {
        try {
            val src = File(srcPath)
            val dst = File(dstPath)
            if (src.isDirectory) {
                if (src.copyRecursively(dst, overwrite = true)) return true
            } else {
                dst.parentFile?.mkdirs()
                FileInputStream(src).use { input ->
                    FileOutputStream(dst).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                return true
            }
        } catch (_: Throwable) {
        }
        val (code, _) = shellExec("cp -a -- '${escapeShell(srcPath)}' '${escapeShell(dstPath)}'")
        return code == 0 && File(dstPath).exists()
    }

    override fun readBytes(path: String, offset: Long, length: Int): ByteArray {
        val file = File(path)
        if (!file.exists() || !file.isFile) return ByteArray(0)
        val safeLen = length.coerceIn(0, 512 * 1024)
        RandomAccessFile(file, "r").use { raf ->
            if (offset >= raf.length()) return ByteArray(0)
            raf.seek(offset)
            val remaining = (raf.length() - offset).coerceAtMost(safeLen.toLong()).toInt()
            val buffer = ByteArray(remaining)
            val read = raf.read(buffer)
            return if (read <= 0) ByteArray(0) else if (read < buffer.size) buffer.copyOf(read) else buffer
        }
    }

    override fun getFileSize(path: String): Long {
        val file = File(path)
        return if (file.exists() && file.isFile) file.length() else -1L
    }

    override fun writeBytes(path: String, data: ByteArray, append: Boolean): Boolean {
        return try {
            val f = File(path)
            f.parentFile?.mkdirs()
            FileOutputStream(f, append).use { it.write(data) }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun getPathStats(path: String): String {
        val target = File(path)
        if (!target.exists()) return "0|0|0|missing"
        var bytes = 0L
        var files = 0
        var dirs = 0
        if (target.isFile) {
            bytes = target.length()
            files = 1
        } else {
            val queue = ArrayDeque<File>()
            queue.add(target)
            var visited = 0
            while (queue.isNotEmpty() && visited < 15_000) {
                val cur = queue.removeFirst()
                visited++
                val kids = try {
                    cur.listFiles()
                } catch (_: Throwable) {
                    null
                } ?: continue
                for (k in kids) {
                    if (k.isDirectory) {
                        dirs++
                        queue.add(k)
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
        return "$bytes|$files|$dirs|$perms"
    }

    override fun searchRecursive(
        rootPath: String,
        query: String,
        showHidden: Boolean,
        maxResults: Int
    ): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val results = mutableListOf<String>()
        val queue = ArrayDeque<File>()
        queue.add(File(rootPath))
        var visited = 0
        while (queue.isNotEmpty() && results.size < maxResults && visited < 10_000) {
            val dir = queue.removeFirst()
            visited++
            val kids = try {
                dir.listFiles()
            } catch (_: Throwable) {
                null
            } ?: continue
            for (f in kids) {
                val hidden = f.name.startsWith(".") || f.isHidden
                if (!showHidden && hidden) continue
                if (f.name.lowercase().contains(q)) {
                    results.add(encodeLine(f, hidden))
                    if (results.size >= maxResults) break
                }
                if (f.isDirectory) queue.add(f)
            }
        }
        return results
    }

    override fun getUidInfo(): String {
        val uid = Process.myUid()
        return when (uid) {
            0 -> "root (uid=0)"
            2000 -> "shell/ADB (uid=2000)"
            else -> "uid=$uid"
        }
    }

    override fun execCommand(command: String): String {
        val (code, out) = shellExec(command)
        val trimmed = if (out.length > 64_000) out.take(64_000) + "\n...(truncated)" else out
        return "$code|$trimmed"
    }

    private fun escapeShell(s: String): String = s.replace("'", "'\\''")

    private fun shellExec(cmd: String): Pair<Int, String> {
        return try {
            val proc = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            code to out
        } catch (t: Throwable) {
            -1 to (t.message ?: "shell exec error")
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
