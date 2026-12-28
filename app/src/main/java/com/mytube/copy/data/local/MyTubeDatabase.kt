package com.mytube.copy.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.mytube.copy.data.local.dao.CachedVideoDao
import com.mytube.copy.data.local.dao.SavedPlaylistDao
import com.mytube.copy.data.local.dao.SearchHistoryDao
import com.mytube.copy.data.local.dao.SubscribedChannelDao
import com.mytube.copy.data.local.dao.WatchHistoryDao
import com.mytube.copy.data.local.entity.CachedVideoEntity
import com.mytube.copy.data.local.entity.SavedPlaylistEntity
import com.mytube.copy.data.local.entity.SearchHistoryEntity
import com.mytube.copy.data.local.entity.SubscribedChannelEntity
import com.mytube.copy.data.local.entity.WatchHistoryEntity

@Database(
    entities = [
        CachedVideoEntity::class,
        WatchHistoryEntity::class,
        SavedPlaylistEntity::class,
        SubscribedChannelEntity::class,
        SearchHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MyTubeDatabase : RoomDatabase() {
    abstract fun cachedVideoDao(): CachedVideoDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun savedPlaylistDao(): SavedPlaylistDao
    abstract fun subscribedChannelDao(): SubscribedChannelDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        const val DATABASE_NAME = "mytube_database.db"
    }
}
