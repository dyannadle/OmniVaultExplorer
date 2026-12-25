package com.omnivault.explorer.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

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
                        // Skip unsafe zip-slip entry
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

    suspend fun listZipContents(zipFile: File): List<String> = withContext(Dispatchers.IO) {
        val items = mutableListOf<String>()
        try {
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null && items.size < 200) {
                    items.add(entry.name)
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (_: Throwable) {
        }
        items
    }
}
