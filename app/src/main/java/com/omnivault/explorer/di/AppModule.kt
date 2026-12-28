package com.omnivault.explorer.di

import android.content.Context
import androidx.room.Room
import com.omnivault.explorer.core.database.BookmarkDao
import com.omnivault.explorer.core.database.FavoriteDao
import com.omnivault.explorer.core.database.OmniVaultDatabase
import com.omnivault.explorer.core.database.OperationHistoryDao
import com.omnivault.explorer.core.database.RecentFileDao
import com.omnivault.explorer.core.database.SavedSearchDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OmniVaultDatabase {
        return Room.databaseBuilder(
            context,
            OmniVaultDatabase::class.java,
            OmniVaultDatabase.DB_NAME
        ).fallbackToDestructiveMigration().build()
    }

    @Provides
    fun provideRecentFileDao(db: OmniVaultDatabase): RecentFileDao = db.recentFileDao()

    @Provides
    fun provideFavoriteDao(db: OmniVaultDatabase): FavoriteDao = db.favoriteDao()

    @Provides
    fun provideBookmarkDao(db: OmniVaultDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    fun provideOperationHistoryDao(db: OmniVaultDatabase): OperationHistoryDao = db.operationHistoryDao()

    @Provides
    fun provideSavedSearchDao(db: OmniVaultDatabase): SavedSearchDao = db.savedSearchDao()

    @Provides
    @Singleton
    fun provideFileOperationEngine(
        operationHistoryDao: OperationHistoryDao
    ): com.omnivault.explorer.domain.repository.FileOperationRepository =
        com.omnivault.explorer.data.repositories.FileOperationEngine(operationHistoryDao)
}
