package com.omnivault.explorer.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RecentFileEntity::class,
        FavoriteEntity::class,
        BookmarkEntity::class,
        FileTagEntity::class,
        OperationHistoryEntity::class,
        SavedSearchEntity::class,
        CollectionEntity::class,
        CollectionItemEntity::class,
        StorageScanHistoryEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class OmniVaultDatabase : RoomDatabase() {
    abstract fun recentFileDao(): RecentFileDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun operationHistoryDao(): OperationHistoryDao
    abstract fun savedSearchDao(): SavedSearchDao
    abstract fun fileTagDao(): FileTagDao
    abstract fun collectionDao(): CollectionDao
    abstract fun storageScanDao(): StorageScanDao

    companion object {
        const val DB_NAME = "omnivault_metadata.db"

        const val SQL_CREATE_COLLECTIONS =
            "CREATE TABLE IF NOT EXISTS `collections` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `accentHex` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"

        const val SQL_CREATE_COLLECTION_ITEMS =
            "CREATE TABLE IF NOT EXISTS `collection_items` (`collectionId` INTEGER NOT NULL, `fileUri` TEXT NOT NULL, `name` TEXT NOT NULL, `sizeBytes` INTEGER, `isDirectory` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`collectionId`, `fileUri`))"

        const val SQL_CREATE_STORAGE_SCAN_HISTORY =
            "CREATE TABLE IF NOT EXISTS `storage_scan_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `rootPath` TEXT NOT NULL, `totalScannedBytes` INTEGER NOT NULL, `totalFiles` INTEGER NOT NULL, `duplicateGroups` INTEGER NOT NULL, `reclaimableBytes` INTEGER NOT NULL, `emptyFolderCount` INTEGER NOT NULL, `topCategory` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `scannedAt` INTEGER NOT NULL)"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(SQL_CREATE_COLLECTIONS)
                db.execSQL(SQL_CREATE_COLLECTION_ITEMS)
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(SQL_CREATE_STORAGE_SCAN_HISTORY)
            }
        }
    }
}
