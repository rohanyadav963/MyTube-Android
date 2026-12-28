package com.mytube.copy.di

import android.content.Context
import androidx.room.Room
import com.mytube.copy.data.local.MyTubeDatabase
import com.mytube.copy.data.local.dao.CachedVideoDao
import com.mytube.copy.data.local.dao.SavedPlaylistDao
import com.mytube.copy.data.local.dao.SearchHistoryDao
import com.mytube.copy.data.local.dao.SubscribedChannelDao
import com.mytube.copy.data.local.dao.WatchHistoryDao
import com.mytube.copy.ui.state.RoomLibraryPersistence
import com.mytube.copy.ui.state.UserLibraryPersistence
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class RemoteDataSource

@Module
@InstallIn(SingletonComponent::class)
abstract class PersistenceBindingModule {

    @Binds
    @Singleton
    abstract fun bindUserLibraryPersistence(
        impl: RoomLibraryPersistence
    ): UserLibraryPersistence
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideMyTubeDatabase(
        @ApplicationContext context: Context
    ): MyTubeDatabase {
        return Room.databaseBuilder(
            context,
            MyTubeDatabase::class.java,
            MyTubeDatabase.DATABASE_NAME
        )
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideCachedVideoDao(db: MyTubeDatabase): CachedVideoDao = db.cachedVideoDao()

    @Provides
    fun provideWatchHistoryDao(db: MyTubeDatabase): WatchHistoryDao = db.watchHistoryDao()

    @Provides
    fun provideSavedPlaylistDao(db: MyTubeDatabase): SavedPlaylistDao = db.savedPlaylistDao()

    @Provides
    fun provideSubscribedChannelDao(db: MyTubeDatabase): SubscribedChannelDao =
        db.subscribedChannelDao()

    @Provides
    fun provideSearchHistoryDao(db: MyTubeDatabase): SearchHistoryDao = db.searchHistoryDao()
}
