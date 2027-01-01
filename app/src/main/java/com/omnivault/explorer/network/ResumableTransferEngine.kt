package com.omnivault.explorer.network

import com.omnivault.explorer.tools.BackupManifestManager
import java.io.File
import java.io.RandomAccessFile

data class TransferCheckpoint(
    val sourcePath: String,
    val destPath: String,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val expectedSha256: String
)

data class ResumableTransferResult(
    val outputFile: File,
    val bytesCopied: Long,
    val resumedFromBytes: Long,
    val sha256Verified: Boolean,
    val durationMs: Long
)

/**
 * Pure-Kotlin chunked resumable file transfer engine (256 KB chunks):
 * - Writes progress to a sidecar .ovmeta file so interrupted transfers resume seamlessly
 * - Verifies final SHA-256 checksum before atomically renaming .ovpart -> final file
 */
object ResumableTransferEngine {

    const val CHUNK_SIZE_BYTES = 256 * 1024

    fun partFile(destFile: File): File = File(destFile.parentFile, "${destFile.name}.ovpart")
    fun metaFile(destFile: File): File = File(destFile.parentFile, "${destFile.name}.ovmeta")

    fun computeEtaSeconds(remainingBytes: Long, bytesPerSec: Long): Long {
        if (bytesPerSec <= 0L || remainingBytes <= 0L) return 0L
        return (remainingBytes + bytesPerSec - 1L) / bytesPerSec
    }

    fun copyWithResume(
        source: File,
        dest: File,
        simulateStopAfterBytes: Long? = null,
        verifySha256: Boolean = true,
        onProgress: (done: Long, total: Long, speedBps: Long, etaSec: Long) -> Unit = { _, _, _, _ -> }
    ): Result<ResumableTransferResult> = runCatching {
        require(source.exists() && source.isFile) { "Source file not found" }
        val startMs = System.currentTimeMillis()
        dest.parentFile?.mkdirs()

        val total = source.length()
        val expectedHash = if (verifySha256) BackupManifestManager.computeSha256(source) else ""
        val pFile = partFile(dest)
        val mFile = metaFile(dest)

        val savedMeta = readCheckpoint(mFile)
        val resumeOffset = if (
            savedMeta != null &&
            savedMeta.totalBytes == total &&
            savedMeta.expectedSha256 == expectedHash &&
            pFile.exists() &&
            pFile.length() in 0L..total
        ) {
            minOf(savedMeta.bytesTransferred, pFile.length())
        } else {
            pFile.delete()
            0L
        }

        var done = resumeOffset
        val buf = ByteArray(CHUNK_SIZE_BYTES)
        RandomAccessFile(source, "r").use { srcRaf ->
            RandomAccessFile(pFile, "rw").use { dstRaf ->
                srcRaf.seek(resumeOffset)
                dstRaf.seek(resumeOffset)
                while (done < total) {
                    val remaining = total - done
                    val limit = if (simulateStopAfterBytes != null) {
                        minOf(remaining, (simulateStopAfterBytes - done).coerceAtLeast(0L))
                    } else remaining
                    if (simulateStopAfterBytes != null && limit <= 0L) break

                    val toRead = minOf(buf.size.toLong(), limit).toInt()
                    val n = srcRaf.read(buf, 0, toRead)
                    if (n <= 0) break
                    dstRaf.write(buf, 0, n)
                    done += n
                    writeCheckpoint(mFile, TransferCheckpoint(source.absolutePath, dest.absolutePath, total, done, expectedHash))

                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val speed = ((done - resumeOffset) * 1000L) / elapsed
                    onProgress(done, total, speed, computeEtaSeconds(total - done, speed))
                }
            }
        }

        if (done < total) {
            error("Paused at $done/$total bytes (resumable checkpoint saved)")
        }

        val verified = if (verifySha256) {
            val actualHash = BackupManifestManager.computeSha256(pFile)
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                pFile.delete()
                mFile.delete()
                error("SHA-256 verification failed after transfer")
            }
            true
        } else false

        if (dest.exists()) dest.delete()
        if (!pFile.renameTo(dest)) {
            pFile.copyTo(dest, overwrite = true)
            pFile.delete()
        }
        mFile.delete()

        ResumableTransferResult(
            outputFile = dest,
            bytesCopied = done,
            resumedFromBytes = resumeOffset,
            sha256Verified = verified,
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    private fun writeCheckpoint(file: File, cp: TransferCheckpoint) {
        val text = listOf(cp.sourcePath, cp.destPath, cp.totalBytes.toString(), cp.bytesTransferred.toString(), cp.expectedSha256)
            .joinToString("\n")
        file.writeText(text, Charsets.UTF_8)
    }

    private fun readCheckpoint(file: File): TransferCheckpoint? {
        if (!file.exists()) return null
        return runCatching {
            val lines = file.readLines(Charsets.UTF_8)
            if (lines.size < 5) return null
            TransferCheckpoint(
                sourcePath = lines[0],
                destPath = lines[1],
                totalBytes = lines[2].toLong(),
                bytesTransferred = lines[3].toLong(),
                expectedSha256 = lines[4]
            )
        }.getOrNull()
    }
}
