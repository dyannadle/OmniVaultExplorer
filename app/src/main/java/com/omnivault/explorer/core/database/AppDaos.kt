package com.omnivault.explorer.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentFileDao {
    @Query("SELECT * FROM recent_files ORDER BY openedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 30): Flow<List<RecentFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: RecentFileEntity)

    @Query("DELETE FROM recent_files WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)

    @Query("DELETE FROM recent_files")
    suspend fun clearAll()
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE uri = :uri)")
    suspend fun exists(uri: String): Boolean
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)
}

@Dao
interface OperationHistoryDao {
    @Query("SELECT * FROM operation_history ORDER BY timestamp DESC LIMIT :limit")
    fun observeHistory(limit: Int = 50): Flow<List<OperationHistoryEntity>>

    @Insert
    suspend fun insert(item: OperationHistoryEntity)

    @Query("DELETE FROM operation_history")
    suspend fun clearAll()
}

@Dao
interface SavedSearchDao {
    @Query("SELECT * FROM saved_searches ORDER BY createdAt DESC LIMIT 20")
    fun observeSavedSearches(): Flow<List<SavedSearchEntity>>

    @Insert
    suspend fun insert(item: SavedSearchEntity)

    @Query("DELETE FROM saved_searches WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface FileTagDao {
    @Query("SELECT * FROM file_tags ORDER BY createdAt DESC")
    fun observeAllTags(): Flow<List<FileTagEntity>>

    @Query("SELECT * FROM file_tags WHERE fileUri = :fileUri ORDER BY tag ASC")
    fun observeTagsForFile(fileUri: String): Flow<List<FileTagEntity>>

    @Query("SELECT * FROM file_tags WHERE tag = :tag ORDER BY createdAt DESC")
    fun observeFilesByTag(tag: String): Flow<List<FileTagEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM file_tags WHERE fileUri = :fileUri AND tag = :tag)")
    suspend fun exists(fileUri: String, tag: String): Boolean

    @Insert
    suspend fun insert(item: FileTagEntity)

    @Query("DELETE FROM file_tags WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM file_tags WHERE fileUri = :fileUri AND tag = :tag")
    suspend fun deleteTagForFile(fileUri: String, tag: String)
}

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY createdAt DESC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collection_items ORDER BY addedAt DESC")
    fun observeAllCollectionItems(): Flow<List<CollectionItemEntity>>

    @Query("SELECT * FROM collection_items WHERE collectionId = :collectionId ORDER BY addedAt DESC")
    fun observeItems(collectionId: Long): Flow<List<CollectionItemEntity>>

    @Insert
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    suspend fun renameCollection(id: Long, name: String)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollection(id: Long)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId")
    suspend fun deleteAllItemsForCollection(collectionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: CollectionItemEntity)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND fileUri = :fileUri")
    suspend fun removeItem(collectionId: Long, fileUri: String)
}

@Dao
interface StorageScanDao {
    @Query("SELECT * FROM storage_scan_history ORDER BY scannedAt DESC LIMIT :limit")
    fun observeHistory(limit: Int = 20): Flow<List<StorageScanHistoryEntity>>

    @Insert
    suspend fun insert(entry: StorageScanHistoryEntity)

    @Query("DELETE FROM storage_scan_history")
    suspend fun clearAll()
}
