package com.omnivault.explorer.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room stores app metadata only — never actual file contents, plaintext passwords,
 * OAuth tokens, or encryption keys.
 */
@Entity(tableName = "recent_files")
data class RecentFileEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val mimeType: String?,
    val sizeBytes: Long?,
    val providerName: String,
    val openedAt: Long
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val uri: String,
    val label: String,
    val isDirectory: Boolean,
    val providerName: String,
    val addedAt: Long
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val createdAt: Long
)

@Entity(tableName = "file_tags")
data class FileTagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fileUri: String,
    val tag: String,
    val createdAt: Long
)

@Entity(tableName = "operation_history")
data class OperationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val operationType: String,
    val status: String,
    val itemCount: Int,
    val summary: String,
    val timestamp: Long
)

@Entity(tableName = "saved_searches")
data class SavedSearchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val query: String,
    val scopeUri: String?,
    val createdAt: Long
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val accentHex: Long = 0xFF38BDF8L,
    val createdAt: Long
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "fileUri"]
)
data class CollectionItemEntity(
    val collectionId: Long,
    val fileUri: String,
    val name: String,
    val sizeBytes: Long?,
    val isDirectory: Boolean,
    val addedAt: Long
)

@Entity(tableName = "storage_scan_history")
data class StorageScanHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val rootPath: String,
    val totalScannedBytes: Long,
    val totalFiles: Int,
    val duplicateGroups: Int,
    val reclaimableBytes: Long,
    val emptyFolderCount: Int,
    val topCategory: String,
    val durationMs: Long,
    val scannedAt: Long
)
