package com.omnivault.explorer.data.repositories

import android.os.StatFs
import com.omnivault.explorer.core.database.OperationHistoryDao
import com.omnivault.explorer.core.database.OperationHistoryEntity
import com.omnivault.explorer.domain.model.ConflictPolicy
import com.omnivault.explorer.domain.model.DomainFileEntry
import com.omnivault.explorer.domain.model.FileOperationError
import com.omnivault.explorer.domain.model.OperationProgress
import com.omnivault.explorer.domain.model.OperationResult
import com.omnivault.explorer.domain.model.OperationStatus
import com.omnivault.explorer.domain.model.OperationType
import com.omnivault.explorer.domain.model.StorageResult
import com.omnivault.explorer.domain.repository.FileOperationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared streaming File Operation Engine implementing the Master Spec Section 10 pipeline:
 * validate source -> validate destination -> prevent directory self-copy -> free-space check ->
 * conflict policy (REPLACE / SKIP / KEEP_BOTH) -> 64 KB buffered streaming copy ->
 * optional SHA-256 verification -> safe delete after verified move -> Room history logging.
 */
@Singleton
class FileOperationEngine @Inject constructor(
    private val operationHistoryDao: OperationHistoryDao?
) : FileOperationRepository {

    private val _activeOperations = MutableStateFlow<List<OperationProgress>>(emptyList())
    override val activeOperations: StateFlow<List<OperationProgress>> = _activeOperations.asStateFlow()

    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    override suspend fun copy(
        sources: List<DomainFileEntry>,
        destinationDir: String,
        conflictPolicy: ConflictPolicy,
        verifyChecksum: Boolean
    ): OperationResult = executeTransfer(
        type = OperationType.COPY,
        sources = sources,
        destinationDir = destinationDir,
        deleteSourceAfter = false,
        conflictPolicy = conflictPolicy,
        verifyChecksum = verifyChecksum
    )

    override suspend fun move(
        sources: List<DomainFileEntry>,
        destinationDir: String,
        conflictPolicy: ConflictPolicy,
        verifyChecksum: Boolean
    ): OperationResult = executeTransfer(
        type = OperationType.MOVE,
        sources = sources,
        destinationDir = destinationDir,
        deleteSourceAfter = true,
        conflictPolicy = conflictPolicy,
        verifyChecksum = verifyChecksum
    )

    override suspend fun delete(sources: List<DomainFileEntry>): OperationResult = withContext(Dispatchers.IO) {
        val opId = UUID.randomUUID().toString()
        val cancel = AtomicBoolean(false)
        cancelFlags[opId] = cancel

        var succeeded = 0
        var failed = 0
        val errors = mutableListOf<FileOperationError>()

        publish(
            OperationProgress(
                operationId = opId,
                type = OperationType.DELETE,
                status = OperationStatus.RUNNING,
                totalItems = sources.size
            )
        )

        for ((idx, entry) in sources.withIndex()) {
            if (cancel.get()) {
                val res = finalizeOperation(opId, OperationType.DELETE, OperationStatus.CANCELLED, succeeded, 0, failed, errors, "Cancelled after $succeeded deleted")
                cancelFlags.remove(opId)
                return@withContext res
            }
            update(opId) { it.copy(currentFileName = entry.name, completedItems = idx) }
            val f = File(entry.uri)
            if (!f.exists()) {
                failed++
                errors.add(FileOperationError(entry.name, "File no longer exists"))
                continue
            }
            val ok = runCatching { if (f.isDirectory) f.deleteRecursively() else f.delete() }.getOrDefault(false)
            if (ok) succeeded++
            else {
                failed++
                errors.add(FileOperationError(entry.name, "Permission denied or read-only"))
            }
        }

        val status = computeFinalStatus(succeeded, 0, failed)
        val summary = buildSummary(OperationType.DELETE, succeeded, 0, failed)
        val result = finalizeOperation(opId, OperationType.DELETE, status, succeeded, 0, failed, errors, summary)
        cancelFlags.remove(opId)
        result
    }

    override suspend fun calculateSha256(entry: DomainFileEntry): StorageResult<String> = withContext(Dispatchers.IO) {
        val file = File(entry.uri)
        if (!file.exists() || !file.isFile) {
            return@withContext StorageResult.Error("Cannot hash missing file or directory: ${entry.name}")
        }
        sha256File(file)
    }

    override fun cancel(operationId: String) {
        cancelFlags[operationId]?.set(true)
    }

    override fun dismissCompleted() {
        _activeOperations.value = _activeOperations.value.filter { it.status == OperationStatus.RUNNING || it.status == OperationStatus.PENDING }
    }

    private suspend fun executeTransfer(
        type: OperationType,
        sources: List<DomainFileEntry>,
        destinationDir: String,
        deleteSourceAfter: Boolean,
        conflictPolicy: ConflictPolicy,
        verifyChecksum: Boolean
    ): OperationResult = withContext(Dispatchers.IO) {
        val opId = UUID.randomUUID().toString()
        val cancel = AtomicBoolean(false)
        cancelFlags[opId] = cancel

        val destRoot = File(destinationDir)
        if (!destRoot.exists() && !destRoot.mkdirs()) {
            val err = listOf(FileOperationError(destinationDir, "Cannot create destination folder"))
            val res = finalizeOperation(opId, type, OperationStatus.FAILED, 0, 0, sources.size, err, "Destination unavailable")
            cancelFlags.remove(opId)
            return@withContext res
        }

        val totalBytes = sources.sumOf { entry ->
            val f = File(entry.uri)
            if (f.exists()) computeTotalSize(f) else 0L
        }

        // Accurate free-space check using POSIX File.usableSpace with StatFs fallback
        val freeBytes = destRoot.usableSpace.takeIf { it > 0L }
            ?: runCatching { StatFs(destRoot.path).availableBytes }.getOrNull()?.takeIf { it > 0L }
        if (freeBytes != null && totalBytes > 0L && freeBytes < totalBytes) {
            val err = listOf(FileOperationError(destRoot.name, "Insufficient free space (need $totalBytes B, have $freeBytes B)"))
            val res = finalizeOperation(opId, type, OperationStatus.FAILED, 0, 0, sources.size, err, "Insufficient storage space")
            cancelFlags.remove(opId)
            return@withContext res
        }

        publish(
            OperationProgress(
                operationId = opId,
                type = type,
                status = OperationStatus.RUNNING,
                totalItems = sources.size,
                totalBytes = totalBytes
            )
        )

        var succeeded = 0
        var skipped = 0
        var failed = 0
        var copiedBytes = 0L
        val errors = mutableListOf<FileOperationError>()

        for ((idx, entry) in sources.withIndex()) {
            if (cancel.get()) {
                val res = finalizeOperation(opId, type, OperationStatus.CANCELLED, succeeded, skipped, failed, errors, "Cancelled ($succeeded done, $skipped skipped)")
                cancelFlags.remove(opId)
                return@withContext res
            }

            val src = File(entry.uri)
            update(opId) { it.copy(currentFileName = entry.name, completedItems = idx) }

            if (!src.exists()) {
                failed++
                errors.add(FileOperationError(entry.name, "Source does not exist"))
                continue
            }

            // Guard against copying or moving a directory into itself / descendant
            if (src.isDirectory && isSubPathOrSame(src, destRoot)) {
                failed++
                errors.add(FileOperationError(entry.name, "Cannot ${type.label.lowercase()} a folder into itself"))
                continue
            }

            var target = File(destRoot, src.name)
            if (target.exists()) {
                when (conflictPolicy) {
                    ConflictPolicy.SKIP -> {
                        skipped++
                        continue
                    }
                    ConflictPolicy.KEEP_BOTH -> {
                        target = resolveUniqueTarget(destRoot, src.name)
                    }
                    ConflictPolicy.REPLACE -> {
                        if (src.canonicalPath == target.canonicalPath) {
                            skipped++
                            continue
                        }
                    }
                    ConflictPolicy.ASK -> {
                        // Safe non-destructive fallback when caller didn't supply a resolved policy
                        target = resolveUniqueTarget(destRoot, src.name)
                    }
                }
            }

            // Fast same-filesystem atomic rename for MOVE when no recursive conflict merge needed
            if (deleteSourceAfter && !src.isDirectory && !target.exists()) {
                if (runCatching { src.renameTo(target) }.getOrDefault(false)) {
                    copiedBytes += target.length()
                    succeeded++
                    update(opId) { it.copy(bytesCopied = copiedBytes, succeededCount = succeeded) }
                    continue
                }
            }

            val copyRes = copyRecursiveStreaming(
                src = src,
                dst = target,
                cancel = cancel,
                verifyChecksum = verifyChecksum,
                onChunk = { delta ->
                    copiedBytes += delta
                    update(opId) { it.copy(bytesCopied = copiedBytes) }
                }
            )

            if (copyRes.isSuccess) {
                if (deleteSourceAfter) {
                    val deleted = runCatching { if (src.isDirectory) src.deleteRecursively() else src.delete() }.getOrDefault(false)
                    if (!deleted) {
                        failed++
                        errors.add(FileOperationError(entry.name, "Copied safely, but could not remove source"))
                        continue
                    }
                }
                succeeded++
            } else {
                if (cancel.get()) {
                    val res = finalizeOperation(opId, type, OperationStatus.CANCELLED, succeeded, skipped, failed, errors, "Cancelled mid-transfer")
                    cancelFlags.remove(opId)
                    return@withContext res
                }
                failed++
                errors.add(FileOperationError(entry.name, copyRes.exceptionOrNull()?.message ?: "Transfer failed"))
            }
        }

        val status = computeFinalStatus(succeeded, skipped, failed)
        val summary = buildSummary(type, succeeded, skipped, failed)
        val res = finalizeOperation(opId, type, status, succeeded, skipped, failed, errors, summary)
        cancelFlags.remove(opId)
        res
    }

    private fun copyRecursiveStreaming(
        src: File,
        dst: File,
        cancel: AtomicBoolean,
        verifyChecksum: Boolean,
        onChunk: (Long) -> Unit
    ): Result<Unit> = runCatching {
        if (src.isDirectory) {
            dst.mkdirs()
            val children = src.listFiles().orEmpty()
            for (child in children) {
                if (cancel.get()) error("Cancelled")
                copyRecursiveStreaming(child, File(dst, child.name), cancel, verifyChecksum, onChunk).getOrThrow()
            }
        } else {
            dst.parentFile?.mkdirs()
            val buf = ByteArray(64 * 1024)
            var lastReport = 0L
            var pending = 0L
            BufferedInputStream(FileInputStream(src), 64 * 1024).use { inp ->
                BufferedOutputStream(FileOutputStream(dst), 64 * 1024).use { out ->
                    while (true) {
                        if (cancel.get()) {
                            runCatching { dst.delete() }
                            error("Cancelled")
                        }
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        pending += n
                        if (pending - lastReport >= 128 * 1024L) {
                            onChunk(pending - lastReport)
                            lastReport = pending
                        }
                    }
                    out.flush()
                }
            }
            if (pending > lastReport) onChunk(pending - lastReport)
            check(dst.length() == src.length()) { "Size mismatch after copy (${dst.length()} != ${src.length()})" }
            if (verifyChecksum) {
                val srcHash = (sha256File(src) as? StorageResult.Success)?.data ?: error("Failed hashing source")
                val dstHash = (sha256File(dst) as? StorageResult.Success)?.data ?: error("Failed hashing copy")
                check(srcHash == dstHash) { "SHA-256 verification failed after copy" }
            }
            runCatching { dst.setLastModified(src.lastModified()) }
        }
    }

    private fun publish(progress: OperationProgress) {
        _activeOperations.value = (listOf(progress) + _activeOperations.value).take(20)
    }

    private fun update(opId: String, transform: (OperationProgress) -> OperationProgress) {
        _activeOperations.value = _activeOperations.value.map { if (it.operationId == opId) transform(it) else it }
    }

    private suspend fun finalizeOperation(
        opId: String,
        type: OperationType,
        status: OperationStatus,
        succeeded: Int,
        skipped: Int,
        failed: Int,
        errors: List<FileOperationError>,
        summary: String
    ): OperationResult {
        val current = _activeOperations.value.firstOrNull { it.operationId == opId }
        val updated = (current ?: OperationProgress(opId, type, status)).copy(
            status = status,
            currentFileName = "",
            completedItems = succeeded + skipped + failed,
            succeededCount = succeeded,
            skippedCount = skipped,
            failedCount = failed,
            errors = errors,
            summary = summary
        )
        if (current != null) {
            update(opId) { updated }
        } else {
            publish(updated)
        }
        runCatching {
            operationHistoryDao?.insert(
                OperationHistoryEntity(
                    operationType = type.name,
                    status = status.name,
                    itemCount = succeeded + skipped + failed,
                    summary = summary,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        return OperationResult(opId, type, status, succeeded, skipped, failed, errors, summary)
    }

    private fun computeTotalSize(file: File): Long {
        if (file.isFile) return file.length()
        return runCatching { file.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)
    }

    companion object {
        fun isSubPathOrSame(parent: File, candidate: File): Boolean {
            return try {
                val p = parent.canonicalPath
                val c = candidate.canonicalPath
                c == p || c.startsWith("$p${File.separator}")
            } catch (_: Throwable) {
                false
            }
        }

        fun resolveUniqueTarget(destDir: File, fileName: String): File {
            val initial = File(destDir, fileName)
            if (!initial.exists()) return initial
            val dot = fileName.lastIndexOf('.')
            val base = if (dot > 0) fileName.substring(0, dot) else fileName
            val ext = if (dot > 0) fileName.substring(dot) else ""
            var counter = 1
            while (counter < 10_000) {
                val candidate = File(destDir, "$base ($counter)$ext")
                if (!candidate.exists()) return candidate
                counter++
            }
            return File(destDir, "${base}_${System.currentTimeMillis()}$ext")
        }

        fun sha256File(file: File): StorageResult<String> = try {
            val md = MessageDigest.getInstance("SHA-256")
            BufferedInputStream(FileInputStream(file), 64 * 1024).use { inp ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            StorageResult.Success(md.digest().joinToString("") { "%02x".format(it) })
        } catch (t: Throwable) {
            StorageResult.Error("SHA-256 failed: ${t.message}", t)
        }

        fun computeFinalStatus(succeeded: Int, skipped: Int, failed: Int): OperationStatus = when {
            failed == 0 -> OperationStatus.COMPLETED
            succeeded > 0 || skipped > 0 -> OperationStatus.PARTIAL
            else -> OperationStatus.FAILED
        }

        fun buildSummary(type: OperationType, succeeded: Int, skipped: Int, failed: Int): String {
            return buildString {
                append("${type.label}: $succeeded ok")
                if (skipped > 0) append(", $skipped skipped")
                if (failed > 0) append(", $failed failed")
            }
        }
    }
}
