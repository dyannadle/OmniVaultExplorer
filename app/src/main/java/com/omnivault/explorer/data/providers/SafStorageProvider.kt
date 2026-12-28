package com.omnivault.explorer.data.providers

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.omnivault.explorer.domain.model.DomainFileDetails
import com.omnivault.explorer.domain.model.DomainFileEntry
import com.omnivault.explorer.domain.model.StorageCapabilities
import com.omnivault.explorer.domain.model.StorageLocation
import com.omnivault.explorer.domain.model.StorageProviderType
import com.omnivault.explorer.domain.model.StorageResult
import com.omnivault.explorer.domain.repository.StorageProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Storage Access Framework (SAF) provider for user-selected SD cards, USB OTG drives,
 * and scoped document trees using persisted content URIs.
 */
@Singleton
class SafStorageProvider @Inject constructor(
    @ApplicationContext private val context: Context
) : StorageProvider {

    override val type: StorageProviderType = StorageProviderType.SAF

    override val capabilities: StorageCapabilities = StorageCapabilities(
        canList = true,
        canRead = true,
        canWrite = true,
        canCreateDirectory = true,
        canRename = true,
        canDelete = true,
        canMoveAtomically = false,
        supportsHiddenFiles = false,
        supportsFreeSpaceCheck = false
    )

    override suspend fun list(location: StorageLocation, showHidden: Boolean): StorageResult<List<DomainFileEntry>> =
        withContext(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(location.uri) }.getOrNull()
                ?: return@withContext StorageResult.Error("Invalid SAF URI")
            val doc = DocumentFile.fromTreeUri(context, uri)
                ?: DocumentFile.fromSingleUri(context, uri)
                ?: return@withContext StorageResult.Error("SAF permission missing or storage disconnected")
            if (!doc.exists() || !doc.canRead()) {
                return@withContext StorageResult.Error("SAF permission revoked or folder unavailable")
            }
            val list = doc.listFiles().mapNotNull { it.toDomainEntry() }
                .sortedWith(compareBy<DomainFileEntry>({ !it.isDirectory }, { it.name.lowercase() }))
            StorageResult.Success(list)
        }

    override suspend fun getDetails(entry: DomainFileEntry): StorageResult<DomainFileDetails> =
        withContext(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(entry.uri) }.getOrNull()
                ?: return@withContext StorageResult.Error("Invalid SAF URI")
            val doc = DocumentFile.fromSingleUri(context, uri)
                ?: return@withContext StorageResult.Error("SAF item unavailable")
            val mapped = doc.toDomainEntry()
                ?: return@withContext StorageResult.Error("Could not read SAF metadata")
            StorageResult.Success(
                DomainFileDetails(
                    entry = mapped,
                    parentUri = null,
                    createdAt = null,
                    lastAccessedAt = null,
                    extension = mapped.name.substringAfterLast('.', "").takeIf { it.isNotBlank() && !mapped.isDirectory },
                    checksum = null,
                    metadata = mapOf("provider" to type.displayName, "uri" to entry.uri)
                )
            )
        }

    override suspend fun createDirectory(parent: StorageLocation, name: String): StorageResult<DomainFileEntry> =
        withContext(Dispatchers.IO) {
            val clean = name.trim()
            if (clean.isEmpty() || clean.contains('/') || clean.contains('\\')) {
                return@withContext StorageResult.Error("Invalid folder name: '$name'")
            }
            val parentDoc = DocumentFile.fromTreeUri(context, Uri.parse(parent.uri))
                ?: return@withContext StorageResult.Error("SAF parent folder unavailable")
            val created = parentDoc.createDirectory(clean)
                ?: return@withContext StorageResult.Error("SAF could not create folder '$clean'")
            created.toDomainEntry()?.let { StorageResult.Success(it) }
                ?: StorageResult.Error("Created folder metadata unavailable")
        }

    override suspend fun rename(entry: DomainFileEntry, newName: String): StorageResult<DomainFileEntry> =
        withContext(Dispatchers.IO) {
            val doc = DocumentFile.fromSingleUri(context, Uri.parse(entry.uri))
                ?: return@withContext StorageResult.Error("SAF item unavailable")
            if (!doc.renameTo(newName.trim())) {
                return@withContext StorageResult.Error("SAF rename failed for '${entry.name}'")
            }
            doc.toDomainEntry()?.let { StorageResult.Success(it) }
                ?: StorageResult.Error("Renamed item metadata unavailable")
        }

    override suspend fun delete(entry: DomainFileEntry): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            val doc = DocumentFile.fromSingleUri(context, Uri.parse(entry.uri))
                ?: return@withContext StorageResult.Error("SAF item unavailable")
            if (doc.delete()) StorageResult.Success(Unit)
            else StorageResult.Error("SAF delete failed for '${entry.name}'")
        }

    override suspend fun openInputStream(entry: DomainFileEntry): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching<InputStream> {
                context.contentResolver.openInputStream(Uri.parse(entry.uri))
                    ?: error("Resolver returned null InputStream")
            }.fold(
                onSuccess = { StorageResult.Success(it) },
                onFailure = { StorageResult.Error("Cannot read SAF file: ${it.message}", it) }
            )
        }

    override suspend fun openOutputStream(location: StorageLocation, fileName: String): StorageResult<OutputStream> =
        withContext(Dispatchers.IO) {
            runCatching<OutputStream> {
                val parentDoc = DocumentFile.fromTreeUri(context, Uri.parse(location.uri))
                    ?: error("SAF destination tree unavailable")
                val target = parentDoc.findFile(fileName)
                    ?: parentDoc.createFile("application/octet-stream", fileName)
                    ?: error("Could not create SAF file '$fileName'")
                context.contentResolver.openOutputStream(target.uri)
                    ?: error("Resolver returned null OutputStream")
            }.fold(
                onSuccess = { StorageResult.Success(it) },
                onFailure = { StorageResult.Error("Cannot write SAF file: ${it.message}", it) }
            )
        }

    private fun DocumentFile.toDomainEntry(): DomainFileEntry? {
        val label = name ?: return null
        return DomainFileEntry(
            id = uri.toString(),
            name = label,
            uri = uri.toString(),
            mimeType = if (isDirectory) null else type,
            size = if (isDirectory) null else length().takeIf { it >= 0L },
            isDirectory = isDirectory,
            modifiedAt = lastModified().takeIf { it > 0L },
            isHidden = label.startsWith("."),
            canRead = canRead(),
            canWrite = canWrite(),
            providerType = StorageProviderType.SAF
        )
    }
}
