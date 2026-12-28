package com.mytube.copy.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.mytube.copy.data.local.entity.CachedVideoEntity
import com.mytube.copy.data.local.entity.SavedPlaylistEntity
import com.mytube.copy.data.local.entity.SearchHistoryEntity
import com.mytube.copy.data.local.entity.SubscribedChannelEntity
import com.mytube.copy.data.local.entity.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedVideoDao {
    @Query("SELECT * FROM cached_videos WHERE category = :category ORDER BY positionIndex ASC")
    fun observeByCategory(category: String): Flow<List<CachedVideoEntity>>

    @Query("SELECT * FROM cached_videos WHERE category = :category ORDER BY positionIndex ASC")
    suspend fun getByCategory(category: String): List<CachedVideoEntity>

    @Query("SELECT COUNT(*) FROM cached_videos WHERE category = :category")
    suspend fun countByCategory(category: String): Int

    @Query("SELECT COALESCE(MAX(positionIndex), -1) FROM cached_videos WHERE category = :category")
    suspend fun getMaxPositionIndex(category: String): Int

    @Query("DELETE FROM cached_videos WHERE category = :category")
    suspend fun deleteByCategory(category: String)

    @Query("DELETE FROM cached_videos")
    suspend fun clearAll()

    @Query(
        """
        DELETE FROM cached_videos
        WHERE videoId NOT IN (
            SELECT videoId FROM cached_videos
            ORDER BY cachedAtTimestamp DESC
            LIMIT :maxEntries
        )
        """
    )
    suspend fun pruneToLatest(maxEntries: Int = 100)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(videos: List<CachedVideoEntity>)

    @Transaction
    suspend fun replaceCategory(category: String, videos: List<CachedVideoEntity>) {
        deleteByCategory(category)
        insertAll(videos)
    }
}

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY watchedAtTimestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 40): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE videoId = :videoId LIMIT 1")
    suspend fun getById(videoId: String): WatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WatchHistoryEntity)

    @Query(
        """
        UPDATE watch_history
        SET lastPlaybackPositionMs = :positionMs,
            totalDurationMs = CASE WHEN :totalDurationMs > 0 THEN :totalDurationMs ELSE totalDurationMs END,
            watchedAtTimestamp = :watchedAtTimestamp
        WHERE videoId = :videoId
        """
    )
    suspend fun updateProgress(
        videoId: String,
        positionMs: Long,
        totalDurationMs: Long,
        watchedAtTimestamp: Long
    )

    @Query(
        """
        DELETE FROM watch_history
        WHERE videoId NOT IN (
            SELECT videoId FROM watch_history
            ORDER BY watchedAtTimestamp DESC
            LIMIT :maxEntries
        )
        """
    )
    suspend fun pruneToLatest(maxEntries: Int = 200)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}

@Dao
interface SavedPlaylistDao {
    @Query("SELECT * FROM saved_playlists WHERE playlistType = :type ORDER BY savedAtTimestamp DESC")
    fun observeByType(type: String): Flow<List<SavedPlaylistEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM saved_playlists WHERE videoId = :videoId AND playlistType = :type)")
    suspend fun exists(videoId: String, type: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SavedPlaylistEntity)

    @Query("DELETE FROM saved_playlists WHERE videoId = :videoId AND playlistType = :type")
    suspend fun delete(videoId: String, type: String)
}

@Dao
interface SubscribedChannelDao {
    @Query("SELECT * FROM subscribed_channels ORDER BY subscribedAtTimestamp DESC")
    fun observeAll(): Flow<List<SubscribedChannelEntity>>

    @Query("SELECT COUNT(*) FROM subscribed_channels")
    suspend fun count(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM subscribed_channels WHERE channelId = :channelId)")
    suspend fun exists(channelId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(channel: SubscribedChannelEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(channels: List<SubscribedChannelEntity>)

    @Query("DELETE FROM subscribed_channels WHERE channelId = :channelId")
    suspend fun delete(channelId: String)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAtTimestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 12): Flow<List<SearchHistoryEntity>>

    @Query("SELECT COUNT(*) FROM search_history")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SearchHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(items: List<SearchHistoryEntity>)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}
