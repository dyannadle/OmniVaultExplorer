package com.omnivault.explorer.data.providers

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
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
 * Read-only MediaStore collection provider supporting location uris:
 * "mediastore://images", "mediastore://video", "mediastore://audio".
 */
@Singleton
class MediaStoreProvider @Inject constructor(
    @ApplicationContext private val context: Context
) : StorageProvider {

    override val type: StorageProviderType = StorageProviderType.MEDIA_STORE

    override val capabilities: StorageCapabilities = StorageCapabilities(
        canList = true,
        canRead = true,
        canWrite = false,
        canCreateDirectory = false,
        canRename = false,
        canDelete = false,
        canMoveAtomically = false,
        supportsHiddenFiles = false,
        supportsFreeSpaceCheck = false
    )

    override suspend fun list(location: StorageLocation, showHidden: Boolean): StorageResult<List<DomainFileEntry>> =
        withContext(Dispatchers.IO) {
            val collection = when (location.uri.lowercase()) {
                "mediastore://images" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                "mediastore://video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                "mediastore://audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                else -> return@withContext StorageResult.Error("Unsupported MediaStore collection: ${location.uri}")
            }
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED
            )
            val entries = mutableListOf<DomainFileEntry>()
            try {
                context.contentResolver.query(
                    collection, projection, null, null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val modIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    while (cursor.moveToNext() && entries.size < 500) {
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: continue
                        val uri = ContentUris.withAppendedId(collection, id).toString()
                        val modSec = cursor.getLong(modIdx)
                        entries.add(
                            DomainFileEntry(
                                id = uri,
                                name = name,
                                uri = uri,
                                mimeType = cursor.getString(mimeIdx),
                                size = cursor.getLong(sizeIdx).takeIf { it >= 0L },
                                isDirectory = false,
                                modifiedAt = if (modSec > 0L) modSec * 1000L else null,
                                isHidden = false,
                                canRead = true,
                                canWrite = false,
                                providerType = StorageProviderType.MEDIA_STORE
                            )
                        )
                    }
                }
                StorageResult.Success(entries)
            } catch (t: Throwable) {
                StorageResult.Error("MediaStore query failed (permission may be denied): ${t.message}", t)
            }
        }

    override suspend fun getDetails(entry: DomainFileEntry): StorageResult<DomainFileDetails> =
        StorageResult.Success(
            DomainFileDetails(
                entry = entry,
                parentUri = null,
                createdAt = null,
                lastAccessedAt = null,
                extension = entry.name.substringAfterLast('.', "").takeIf { it.isNotBlank() },
                checksum = null,
                metadata = mapOf("provider" to type.displayName, "uri" to entry.uri)
            )
        )

    override suspend fun createDirectory(parent: StorageLocation, name: String): StorageResult<DomainFileEntry> =
        StorageResult.Error("MediaStore collections do not support creating folders directly.")

    override suspend fun rename(entry: DomainFileEntry, newName: String): StorageResult<DomainFileEntry> =
        StorageResult.Error("MediaStore provider is read-only; rename in the Files explorer.")

    override suspend fun delete(entry: DomainFileEntry): StorageResult<Unit> =
        StorageResult.Error("MediaStore provider is read-only; use Android's MediaStore Trash flow.")

    override suspend fun openInputStream(entry: DomainFileEntry): StorageResult<InputStream> =
        withContext(Dispatchers.IO) {
            runCatching<InputStream> {
                context.contentResolver.openInputStream(Uri.parse(entry.uri))
                    ?: error("Resolver returned null stream")
            }.fold(
                onSuccess = { StorageResult.Success(it) },
                onFailure = { StorageResult.Error("Cannot read MediaStore item: ${it.message}", it) }
            )
        }

    override suspend fun openOutputStream(location: StorageLocation, fileName: String): StorageResult<OutputStream> =
        StorageResult.Error("MediaStore provider is read-only.")
}
