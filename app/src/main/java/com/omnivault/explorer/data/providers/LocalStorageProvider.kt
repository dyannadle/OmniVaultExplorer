package com.omnivault.explorer.data.providers

import android.os.StatFs
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.domain.model.DomainFileDetails
import com.omnivault.explorer.domain.model.DomainFileEntry
import com.omnivault.explorer.domain.model.StorageCapabilities
import com.omnivault.explorer.domain.model.StorageLocation
import com.omnivault.explorer.domain.model.StorageProviderType
import com.omnivault.explorer.domain.model.StorageResult
import com.omnivault.explorer.domain.repository.StorageProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalStorageProvider @Inject constructor() : StorageProvider {

    override val type: StorageProviderType = StorageProviderType.LOCAL

    override val capabilities: StorageCapabilities = StorageCapabilities(
        canList = true,
        canRead = true,
        canWrite = true,
        canCreateDirectory = true,
        canRename = true,
        canDelete = true,
        canMoveAtomically = true,
        supportsHiddenFiles = true,
        supportsFreeSpaceCheck = true
    )

    override suspend fun list(location: StorageLocation, showHidden: Boolean): StorageResult<List<DomainFileEntry>> =
        withContext(Dispatchers.IO) {
            val dir = File(location.uri)
            if (!dir.exists()) return@withContext StorageResult.Error("Directory does not exist: ${dir.path}")
            if (!dir.isDirectory) return@withContext StorageResult.Error("Not a directory: ${dir.path}")
            val children = try {
                dir.listFiles()
            } catch (t: Throwable) {
                return@withContext StorageResult.Error("Permission denied listing ${dir.path}: ${t.message}", t)
            } ?: return@withContext StorageResult.Error("Access denied or storage unavailable: ${dir.path}")

            val mapped = children
                .filter { showHidden || (!it.name.startsWith(".") && !it.isHidden) }
                .map { it.toDomainEntry() }
                .sortedWith(compareBy<DomainFileEntry>({ !it.isDirectory }, { it.name.lowercase() }))
            StorageResult.Success(mapped)
        }

    override suspend fun getDetails(entry: DomainFileEntry): StorageResult<DomainFileDetails> =
        withContext(Dispatchers.IO) {
            val f = File(entry.uri)
            if (!f.exists()) return@withContext StorageResult.Error("File not found: ${entry.name}")
            val meta = mutableMapOf<String, String>()
            meta["readable"] = f.canRead().toString()
            meta["writable"] = f.canWrite().toString()
            meta["provider"] = type.displayName
            StorageResult.Success(
                DomainFileDetails(
                    entry = f.toDomainEntry(),
                    parentUri = f.parentFile?.absolutePath,
                    createdAt = null, // Not reliably exposed on all Android filesystems
                    lastAccessedAt = null,
                    extension = if (f.isFile && f.extension.isNotBlank()) f.extension else null,
                    checksum = null,
                    metadata = meta
                )
            )
        }

    override suspend fun createDirectory(parent: StorageLocation, name: String): StorageResult<DomainFileEntry> =
        withContext(Dispatchers.IO) {
            val clean = name.trim()
            if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean == "." || clean == "..") {
                return@withContext StorageResult.Error("Invalid folder name: '$name'")
            }
            val dir = File(parent.uri, clean)
            if (dir.exists()) return@withContext StorageResult.Error("Already exists: $clean")
            return@withContext if (dir.mkdirs()) {
                StorageResult.Success(dir.toDomainEntry())
            } else {
                StorageResult.Error("Could not create folder '$clean' (permission denied or read-only storage)")
            }
        }

    override suspend fun rename(entry: DomainFileEntry, newName: String): StorageResult<DomainFileEntry> =
        withContext(Dispatchers.IO) {
            val clean = newName.trim()
            if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean == "." || clean == "..") {
                return@withContext StorageResult.Error("Invalid name: '$newName'")
            }
            val src = File(entry.uri)
            if (!src.exists()) return@withContext StorageResult.Error("Source missing: ${entry.name}")
            val parent = src.parentFile ?: return@withContext StorageResult.Error("No parent folder")
            val dst = File(parent, clean)
            if (dst.exists()) return@withContext StorageResult.Error("Target already exists: $clean")
            return@withContext if (src.renameTo(dst)) {
                StorageResult.Success(dst.toDomainEntry())
            } else {
                StorageResult.Error("Rename failed for '${entry.name}'")
            }
        }

    override suspend fun delete(entry: DomainFileEntry): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            val target = File(entry.uri)
            if (!target.exists()) return@withContext StorageResult.Error("Item already missing: ${entry.name}")
            val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
            return@withContext if (ok) {
                StorageResult.Success(Unit)
            } else {
                StorageResult.Error("Could not delete '${entry.name}' (read-only or restricted)")
            }
        }

    override suspend fun openInputStream(entry: DomainFileEntry): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching<InputStream> { FileInputStream(File(entry.uri)) }
                .fold(
                    onSuccess = { StorageResult.Success(it) },
                    onFailure = { StorageResult.Error("Cannot open '${entry.name}' for reading: ${it.message}", it) }
                )
        }

    override suspend fun openOutputStream(location: StorageLocation, fileName: String): StorageResult<OutputStream> =
        withContext(Dispatchers.IO) {
            runCatching<OutputStream> {
                val parent = File(location.uri)
                parent.mkdirs()
                FileOutputStream(File(parent, fileName))
            }.fold(
                onSuccess = { StorageResult.Success(it) },
                onFailure = { StorageResult.Error("Cannot open '$fileName' for writing: ${it.message}", it) }
            )
        }

    override suspend fun freeSpaceBytes(location: StorageLocation): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val target = File(location.uri).let { if (it.exists()) it else it.parentFile }
            if (target != null && target.exists()) StatFs(target.path).availableBytes else null
        }.getOrNull()
    }

    private fun File.toDomainEntry(): DomainFileEntry = DomainFileEntry(
        id = absolutePath,
        name = name,
        uri = absolutePath,
        mimeType = if (isFile) FileUtils.getMimeType(name) else null,
        size = if (isFile) length() else null,
        isDirectory = isDirectory,
        modifiedAt = lastModified().takeIf { it > 0L },
        isHidden = name.startsWith(".") || isHidden,
        canRead = canRead(),
        canWrite = canWrite(),
        providerType = StorageProviderType.LOCAL
    )
}
