package com.omnivault.explorer.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        RecentFileEntity::class,
        FavoriteEntity::class,
        BookmarkEntity::class,
        FileTagEntity::class,
        OperationHistoryEntity::class,
        SavedSearchEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class OmniVaultDatabase : RoomDatabase() {
    abstract fun recentFileDao(): RecentFileDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun operationHistoryDao(): OperationHistoryDao
    abstract fun savedSearchDao(): SavedSearchDao

    companion object {
        const val DB_NAME = "omnivault_metadata.db"
    }
}
