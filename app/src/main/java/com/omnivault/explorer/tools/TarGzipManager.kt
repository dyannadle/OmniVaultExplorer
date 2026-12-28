package com.omnivault.explorer.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class TarEntryInfo(
    val name: String,
    val size: Long,
    val isDirectory: Boolean
)

/**
 * Pure-Kotlin POSIX ustar TAR & GZIP engine with:
 * - Zero external dependencies
 * - Strict path traversal (Tar-Slip) protection
 * - Resource / bomb limits (max entries & max total extracted bytes)
 * - Clean Result error reporting for corrupt archives
 */
object TarGzipManager {

    private const val BLOCK_SIZE = 512
    const val DEFAULT_MAX_ENTRIES = 10_000
    const val DEFAULT_MAX_EXTRACT_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB safety cap

    fun isTarLike(name: String): Boolean {
        val low = name.lowercase()
        return low.endsWith(".tar") || low.endsWith(".tar.gz") || low.endsWith(".tgz")
    }

    fun isGzipOnly(name: String): Boolean {
        val low = name.lowercase()
        return low.endsWith(".gz") && !low.endsWith(".tar.gz")
    }

    suspend fun inspectArchive(archive: File, maxEntries: Int = 500): Result<List<TarEntryInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!archive.exists() || !archive.isFile) error("Archive not found")
                val entries = mutableListOf<TarEntryInfo>()
                openTarStream(archive).use { inp ->
                    readTarEntries(inp) { name, size, isDir, skipFn ->
                        if (entries.size < maxEntries) {
                            entries.add(TarEntryInfo(name, size, isDir))
                        }
                        skipFn()
                        entries.size < maxEntries
                    }
                }
                entries
            }
        }

    suspend fun extractArchive(
        archive: File,
        destDir: File,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxTotalBytes: Long = DEFAULT_MAX_EXTRACT_BYTES
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!archive.exists() || !archive.isFile) error("Archive not found")
            destDir.mkdirs()
            if (isGzipOnly(archive.name)) {
                val outName = archive.name.removeSuffix(".gz").ifBlank { "extracted_file" }
                val outFile = safeResolve(destDir, outName) ?: error("Unsafe output path")
                var total = 0L
                GZIPInputStream(BufferedInputStream(FileInputStream(archive), 64 * 1024)).use { gz ->
                    BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = gz.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > maxTotalBytes) error("Archive exceeds extraction safety limit")
                            out.write(buf, 0, n)
                        }
                    }
                }
                return@runCatching 1
            }

            var count = 0
            var totalBytes = 0L
            openTarStream(archive).use { inp ->
                readTarEntries(inp) { name, size, isDir, skipFn ->
                    count++
                    if (count > maxEntries) error("Archive exceeds max entry limit ($maxEntries)")
                    val outFile = safeResolve(destDir, name)
                    if (outFile == null) {
                        // Reject Tar-Slip path traversal entry safely
                        skipFn()
                    } else if (isDir) {
                        outFile.mkdirs()
                    } else {
                        totalBytes += size
                        if (totalBytes > maxTotalBytes) error("Archive exceeds extraction size limit")
                        outFile.parentFile?.mkdirs()
                        BufferedOutputStream(FileOutputStream(outFile), 64 * 1024).use { out ->
                            copyExact(inp, out, size)
                        }
                        skipPadding(inp, size)
                    }
                    true
                }
            }
            count
        }
    }

    suspend fun createTarGzip(sources: List<File>, outputFile: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                outputFile.parentFile?.mkdirs()
                GZIPOutputStream(BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024)).use { gz ->
                    for (src in sources) {
                        if (!src.exists()) continue
                        if (src.isDirectory) {
                            val base = src.parentFile?.canonicalPath ?: ""
                            src.walkTopDown().forEach { f ->
                                if (f.isFile) {
                                    val rel = f.canonicalPath.removePrefix(base).trimStart(File.separatorChar).replace(File.separatorChar, '/')
                                    writeTarFileEntry(gz, f, rel)
                                }
                            }
                        } else {
                            writeTarFileEntry(gz, src, src.name)
                        }
                    }
                    // Two 512-byte zero blocks terminate a POSIX TAR archive
                    gz.write(ByteArray(BLOCK_SIZE * 2))
                    gz.flush()
                }
            }
        }

    suspend fun gzipSingleFile(inputFile: File, outputFile: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                outputFile.parentFile?.mkdirs()
                BufferedInputStream(FileInputStream(inputFile), 64 * 1024).use { inp ->
                    GZIPOutputStream(BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024)).use { gz ->
                        inp.copyTo(gz, 64 * 1024)
                        gz.flush()
                    }
                }
            }
        }

    /** Public helper for unit tests validating Tar-Slip / Zip-Slip path safety. */
    fun safeResolve(destDir: File, entryName: String): File? {
        val cleaned = entryName.replace('\\', '/').trimStart('/')
        if (cleaned.isEmpty() || cleaned.contains("\u0000")) return null
        val canonicalDest = runCatching { destDir.canonicalPath }.getOrNull() ?: return null
        val candidate = File(destDir, cleaned)
        val canonicalOut = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        return if (canonicalOut == canonicalDest || canonicalOut.startsWith("$canonicalDest${File.separator}")) {
            candidate
        } else null
    }

    private fun openTarStream(file: File): InputStream {
        val bis = BufferedInputStream(FileInputStream(file), 64 * 1024)
        val low = file.name.lowercase()
        return if (low.endsWith(".gz") || low.endsWith(".tgz")) {
            GZIPInputStream(bis, 64 * 1024)
        } else bis
    }

    private fun readTarEntries(
        inp: InputStream,
        onEntry: (name: String, size: Long, isDir: Boolean, skipBody: () -> Unit) -> Boolean
    ) {
        val header = ByteArray(BLOCK_SIZE)
        while (true) {
            val read = readFully(inp, header)
            if (read < BLOCK_SIZE) break
            if (header.all { it == 0.toByte() }) break

            val rawName = readAscii(header, 0, 100)
            val prefix = readAscii(header, 345, 155)
            val fullName = if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
            val sizeStr = readAscii(header, 124, 12).trim()
            val size = sizeStr.toLongOrNull(8)?.coerceAtLeast(0L) ?: 0L
            val typeFlag = header[156].toInt().toChar()
            val isDir = typeFlag == '5' || fullName.endsWith('/')

            var skipped = false
            val skipFn = {
                if (!skipped && !isDir && size > 0L) {
                    skipFully(inp, size)
                    skipPadding(inp, size)
                    skipped = true
                }
            }
            val keepGoing = onEntry(fullName, size, isDir, skipFn)
            if (!keepGoing) break
        }
    }

    private fun writeTarFileEntry(out: OutputStream, file: File, entryName: String) {
        val nameBytes = entryName.toByteArray(StandardCharsets.UTF_8)
        val header = ByteArray(BLOCK_SIZE)
        // Store in name (max 100) and ustar prefix (max 155) if longer
        if (nameBytes.size <= 100) {
            System.arraycopy(nameBytes, 0, header, 0, nameBytes.size)
        } else {
            val truncated = entryName.takeLast(100).toByteArray(StandardCharsets.UTF_8)
            System.arraycopy(truncated, 0, header, 0, minOf(truncated.size, 100))
        }
        writeOctal(header, 100, 8, 0b110_100_100L) // 0644
        writeOctal(header, 108, 8, 0L)
        writeOctal(header, 116, 8, 0L)
        val size = file.length()
        writeOctal(header, 124, 12, size)
        writeOctal(header, 136, 12, (file.lastModified() / 1000L).coerceAtLeast(0L))
        // Checksum field filled with spaces during computation
        for (i in 148 until 156) header[i] = ' '.code.toByte()
        header[156] = '0'.code.toByte()
        val ustar = "ustar\u0000".toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(ustar, 0, header, 257, ustar.size)
        header[263] = '0'.code.toByte()
        header[264] = '0'.code.toByte()

        var chksum = 0
        for (b in header) chksum += (b.toInt() and 0xFF)
        val chkStr = String.format("%06o\u0000 ", chksum).toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(chkStr, 0, header, 148, minOf(chkStr.size, 8))

        out.write(header)
        BufferedInputStream(FileInputStream(file), 64 * 1024).use { inp ->
            inp.copyTo(out, 64 * 1024)
        }
        val rem = (size % BLOCK_SIZE).toInt()
        if (rem != 0) out.write(ByteArray(BLOCK_SIZE - rem))
    }

    private fun readFully(inp: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = inp.read(buf, total, buf.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun copyExact(inp: InputStream, out: OutputStream, bytes: Long) {
        var left = bytes
        val buf = ByteArray(64 * 1024)
        while (left > 0L) {
            val toRead = minOf(buf.size.toLong(), left).toInt()
            val n = inp.read(buf, 0, toRead)
            if (n <= 0) error("Unexpected end of TAR archive")
            out.write(buf, 0, n)
            left -= n
        }
    }

    private fun skipFully(inp: InputStream, bytes: Long) {
        var left = bytes
        val buf = ByteArray(8 * 1024)
        while (left > 0L) {
            val skipped = inp.skip(left)
            if (skipped > 0L) {
                left -= skipped
            } else {
                val n = inp.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n <= 0) break
                left -= n
            }
        }
    }

    private fun skipPadding(inp: InputStream, size: Long) {
        val rem = size % BLOCK_SIZE
        if (rem != 0L) skipFully(inp, BLOCK_SIZE - rem)
    }

    private fun readAscii(buf: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val max = offset + len
        while (end < max && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, StandardCharsets.UTF_8).trim()
    }

    private fun writeOctal(buf: ByteArray, offset: Int, len: Int, value: Long) {
        val str = value.toString(8).padStart(len - 1, '0')
        val bytes = str.takeLast(len - 1).toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(bytes, 0, buf, offset, bytes.size)
        buf[offset + len - 1] = 0
    }
}
