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
