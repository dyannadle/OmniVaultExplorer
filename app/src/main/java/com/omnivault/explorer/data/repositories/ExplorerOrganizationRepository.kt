package com.omnivault.explorer.data.repositories

import com.omnivault.explorer.core.FileEntry
import com.omnivault.explorer.core.FileUtils
import com.omnivault.explorer.core.database.CollectionDao
import com.omnivault.explorer.core.database.CollectionEntity
import com.omnivault.explorer.core.database.CollectionItemEntity
import com.omnivault.explorer.core.database.FavoriteDao
import com.omnivault.explorer.core.database.FavoriteEntity
import com.omnivault.explorer.core.database.FileTagDao
import com.omnivault.explorer.core.database.FileTagEntity
import com.omnivault.explorer.core.database.RecentFileDao
import com.omnivault.explorer.core.database.RecentFileEntity
import com.omnivault.explorer.core.database.SavedSearchDao
import com.omnivault.explorer.core.database.SavedSearchEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates Phase 3 Advanced Explorer metadata in Room:
 * Collections (references without moving originals), Tags, Favorites, Recents (vault excluded),
 * and Saved Searches.
 */
@Singleton
class ExplorerOrganizationRepository @Inject constructor(
    private val favoriteDao: FavoriteDao,
    private val recentFileDao: RecentFileDao,
    private val collectionDao: CollectionDao,
    private val fileTagDao: FileTagDao,
    private val savedSearchDao: SavedSearchDao
) {
    val favorites: Flow<List<FavoriteEntity>> = favoriteDao.observeFavorites()
    val recents: Flow<List<RecentFileEntity>> = recentFileDao.observeRecent(30)
    val collections: Flow<List<CollectionEntity>> = collectionDao.observeCollections()
    val allCollectionItems: Flow<List<CollectionItemEntity>> = collectionDao.observeAllCollectionItems()
    val allTags: Flow<List<FileTagEntity>> = fileTagDao.observeAllTags()
    val savedSearches: Flow<List<SavedSearchEntity>> = savedSearchDao.observeSavedSearches()

    suspend fun toggleFavorite(entry: FileEntry): Boolean {
        val exists = favoriteDao.exists(entry.path)
        if (exists) {
            favoriteDao.deleteByUri(entry.path)
            return false
        }
        favoriteDao.upsert(
            FavoriteEntity(
                uri = entry.path,
                label = entry.name,
                isDirectory = entry.isDirectory,
                providerName = entry.source.name,
                addedAt = System.currentTimeMillis()
            )
        )
        return true
    }

    suspend fun removeFavorite(uri: String) = favoriteDao.deleteByUri(uri)

    /** Records an opened file in Room RecentFiles while strictly excluding encrypted vault files. */
    suspend fun recordRecentOpen(path: String, name: String, sizeBytes: Long?) {
        if (isVaultPath(path, name)) return
        recentFileDao.upsert(
            RecentFileEntity(
                uri = path,
                name = name,
                mimeType = FileUtils.getMimeType(name),
                sizeBytes = sizeBytes,
                providerName = "LOCAL",
                openedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearRecents() = recentFileDao.clearAll()

    suspend fun createCollection(rawName: String, description: String = ""): Long? {
        val valid = validateCollectionName(rawName) ?: return null
        return collectionDao.insertCollection(
            CollectionEntity(
                name = valid,
                description = description.trim(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun renameCollection(id: Long, rawName: String): Boolean {
        val valid = validateCollectionName(rawName) ?: return false
        collectionDao.renameCollection(id, valid)
        return true
    }

    suspend fun deleteCollection(id: Long) {
        collectionDao.deleteAllItemsForCollection(id)
        collectionDao.deleteCollection(id)
    }

    suspend fun addEntriesToCollection(collectionId: Long, entries: List<FileEntry>) {
        val now = System.currentTimeMillis()
        entries.forEach { e ->
            collectionDao.upsertItem(
                CollectionItemEntity(
                    collectionId = collectionId,
                    fileUri = e.path,
                    name = e.name,
                    sizeBytes = if (e.isDirectory) null else e.size,
                    isDirectory = e.isDirectory,
                    addedAt = now
                )
            )
        }
    }

    suspend fun removeFromCollection(collectionId: Long, fileUri: String) {
        collectionDao.removeItem(collectionId, fileUri)
    }

    suspend fun addTagToEntries(entries: List<FileEntry>, rawTag: String): String? {
        val normalized = normalizeTag(rawTag) ?: return null
        val now = System.currentTimeMillis()
        entries.forEach { e ->
            if (!fileTagDao.exists(e.path, normalized)) {
                fileTagDao.insert(
                    FileTagEntity(
                        fileUri = e.path,
                        tag = normalized,
                        createdAt = now
                    )
                )
            }
        }
        return normalized
    }

    suspend fun removeTagById(id: Long) = fileTagDao.deleteById(id)

    suspend fun saveSearch(rawQuery: String, scopeUri: String?): Boolean {
        val cleaned = normalizeSearchQuery(rawQuery) ?: return false
        savedSearchDao.insert(
            SavedSearchEntity(
                query = cleaned,
                scopeUri = scopeUri,
                createdAt = System.currentTimeMillis()
            )
        )
        return true
    }

    suspend fun deleteSavedSearch(id: Long) = savedSearchDao.deleteById(id)

    companion object {
        fun normalizeTag(raw: String): String? {
            val cleaned = raw.trim()
                .removePrefix("#")
                .lowercase()
                .replace(Regex("[^a-z0-9_\\- ]"), "")
                .replace(Regex("\\s+"), "-")
                .trim('-')
            if (cleaned.isEmpty() || cleaned.length > 32) return null
            return cleaned
        }

        fun validateCollectionName(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.length > 48) return null
            if (trimmed.contains('/') || trimmed.contains('\\')) return null
            return trimmed
        }

        fun normalizeSearchQuery(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.length > 100) return null
            return trimmed
        }

        fun isVaultPath(path: String, name: String): Boolean {
            return name.endsWith(".ovault", ignoreCase = true) ||
                path.contains("OmniVault_Vault", ignoreCase = true)
        }
    }
}
