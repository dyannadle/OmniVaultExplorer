package com.omnivault.explorer.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ZipEntryInfo(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val compressedSize: Long,
    val time: Long
)

object ArchiveManager {

    suspend fun createZip(sourceFiles: List<File>, outputZip: File): Boolean = withContext(Dispatchers.IO) {
        return@withContext try {
            outputZip.parentFile?.mkdirs()
            ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
                for (src in sourceFiles) {
                    if (!src.exists()) continue
                    if (src.isDirectory) {
                        val base = src.parentFile?.canonicalPath ?: ""
                        src.walkTopDown().forEach { f ->
                            if (f.isFile) {
                                val entryName = f.canonicalPath.removePrefix(base).trimStart('/')
                                addFileToZip(zos, f, entryName)
                            }
                        }
                    } else {
                        addFileToZip(zos, src, src.name)
                    }
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun addFileToZip(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        BufferedInputStream(FileInputStream(file)).use { bis ->
            bis.copyTo(zos, 32 * 1024)
        }
        zos.closeEntry()
    }

    /** Extract a ZIP file with Zip-Slip path traversal protection. */
    suspend fun extractZip(zipFile: File, destDir: File): Boolean = withContext(Dispatchers.IO) {
        return@withContext try {
            destDir.mkdirs()
            val canonicalDest = destDir.canonicalPath
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    val canonicalOut = outFile.canonicalPath
                    if (!canonicalOut.startsWith("$canonicalDest/")) {
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                            zis.copyTo(bos, 32 * 1024)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun inspectZipEntries(zipFile: File, maxEntries: Int = 500): List<ZipEntryInfo> = withContext(Dispatchers.IO) {
        val list = mutableListOf<ZipEntryInfo>()
        try {
            ZipFile(zipFile).use { zf ->
                val en = zf.entries()
                while (en.hasMoreElements() && list.size < maxEntries) {
                    val e = en.nextElement()
                    list.add(
                        ZipEntryInfo(
                            name = e.name,
                            isDirectory = e.isDirectory,
                            size = e.size.coerceAtLeast(0L),
                            compressedSize = e.compressedSize.coerceAtLeast(0L),
                            time = e.time
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        list.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }

    suspend fun readZipEntryText(zipFile: File, entryName: String, maxBytes: Int = 128 * 1024): String? = withContext(Dispatchers.IO) {
        try {
            ZipFile(zipFile).use { zf ->
                val e = zf.getEntry(entryName) ?: return@withContext null
                zf.getInputStream(e).use { ins ->
                    val buf = ByteArray(maxBytes)
                    val n = ins.read(buf)
                    if (n <= 0) "" else String(buf, 0, n, StandardCharsets.UTF_8)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun extractSingleEntry(zipFile: File, entryName: String, destDir: File): File? = withContext(Dispatchers.IO) {
        try {
            destDir.mkdirs()
            val canonicalDest = destDir.canonicalPath
            ZipFile(zipFile).use { zf ->
                val e = zf.getEntry(entryName) ?: return@withContext null
                val outFile = File(destDir, File(entryName).name)
                if (!outFile.canonicalPath.startsWith("$canonicalDest/")) return@withContext null
                zf.getInputStream(e).use { ins ->
                    BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                        ins.copyTo(bos, 32 * 1024)
                    }
                }
                outFile
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun listZipContents(zipFile: File): List<String> = withContext(Dispatchers.IO) {
        inspectZipEntries(zipFile, 200).map { it.name }
    }
}
