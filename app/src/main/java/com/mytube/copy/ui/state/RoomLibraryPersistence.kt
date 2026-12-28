package com.mytube.copy.ui.state

import com.mytube.copy.data.local.MockCatalogData
import com.mytube.copy.data.local.dao.SavedPlaylistDao
import com.mytube.copy.data.local.dao.SearchHistoryDao
import com.mytube.copy.data.local.dao.SubscribedChannelDao
import com.mytube.copy.data.local.dao.WatchHistoryDao
import com.mytube.copy.data.local.entity.PlaylistType
import com.mytube.copy.data.local.entity.SearchHistoryEntity
import com.mytube.copy.data.local.entity.WatchHistoryEntity
import com.mytube.copy.data.local.mapper.progressFraction
import com.mytube.copy.data.local.mapper.toDomain
import com.mytube.copy.data.local.mapper.toSavedPlaylistEntity
import com.mytube.copy.data.local.mapper.toSubscribedEntity
import com.mytube.copy.data.local.mapper.toWatchHistoryEntity
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.VideoItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

data class PersistedLibraryData(
    val subscribedChannelIds: Set<String> = emptySet(),
    val likedVideos: List<VideoItem> = emptyList(),
    val watchLaterVideos: List<VideoItem> = emptyList(),
    val watchHistory: List<VideoItem> = emptyList(),
    val watchProgressByVideoId: Map<String, Float> = emptyMap(),
    val lastPositionMsByVideoId: Map<String, Long> = emptyMap(),
    val recentSearches: List<String> = emptyList()
)

interface UserLibraryPersistence {
    fun observeAll(): Flow<PersistedLibraryData>
    suspend fun seedDefaultsIfEmpty(
        defaultChannelIds: Set<String>,
        defaultSearches: List<String>
    )
    suspend fun setSubscribed(channel: ChannelItem, subscribed: Boolean)
    suspend fun setLiked(video: VideoItem, liked: Boolean)
    suspend fun setWatchLater(video: VideoItem, saved: Boolean)
    suspend fun recordWatched(video: VideoItem)
    suspend fun updateWatchProgress(video: VideoItem, positionMs: Long, totalDurationMs: Long)
    suspend fun addSearchQuery(query: String)
    suspend fun removeSearchQuery(query: String)
}

@Singleton
class RoomLibraryPersistence @Inject constructor(
    private val watchHistoryDao: WatchHistoryDao,
    private val savedPlaylistDao: SavedPlaylistDao,
    private val subscribedChannelDao: SubscribedChannelDao,
    private val searchHistoryDao: SearchHistoryDao
) : UserLibraryPersistence {

    override fun observeAll(): Flow<PersistedLibraryData> {
        return combine(
            subscribedChannelDao.observeAll(),
            savedPlaylistDao.observeByType(PlaylistType.LIKED),
            savedPlaylistDao.observeByType(PlaylistType.WATCH_LATER),
            watchHistoryDao.observeRecent(40),
            searchHistoryDao.observeRecent(12)
        ) { subs, liked, watchLater, history, searches ->
            val progressMap = buildMap<String, Float> {
                history.forEach { entry ->
                    val frac = entry.progressFraction()
                    if (frac > 0f) put(entry.videoId, frac)
                }
            }
            val positionMap = buildMap<String, Long> {
                history.forEach { entry ->
                    if (entry.lastPlaybackPositionMs > 0L) {
                        put(entry.videoId, entry.lastPlaybackPositionMs)
                    }
                }
            }
            PersistedLibraryData(
                subscribedChannelIds = subs.map { it.channelId }.toSet(),
                likedVideos = liked.map { it.toDomain() },
                watchLaterVideos = watchLater.map { it.toDomain() },
                watchHistory = history.map { it.toDomain() },
                watchProgressByVideoId = progressMap,
                lastPositionMsByVideoId = positionMap,
                recentSearches = searches.map { it.query }
            )
        }
    }

    override suspend fun seedDefaultsIfEmpty(
        defaultChannelIds: Set<String>,
        defaultSearches: List<String>
    ) {
        val now = System.currentTimeMillis()
        if (subscribedChannelDao.count() == 0 && defaultChannelIds.isNotEmpty()) {
            val entities = MockCatalogData.channels
                .filter { it.id in defaultChannelIds }
                .mapIndexed { idx, channel ->
                    channel.toSubscribedEntity(subscribedAtTimestamp = now - idx * 1_000L)
                }
            subscribedChannelDao.insertAllIgnore(entities)
        }
        if (searchHistoryDao.count() == 0 && defaultSearches.isNotEmpty()) {
            val items = defaultSearches.mapIndexed { idx, query ->
                SearchHistoryEntity(query = query, searchedAtTimestamp = now - idx * 1_000L)
            }
            searchHistoryDao.insertAllIgnore(items)
        }
    }

    override suspend fun setSubscribed(channel: ChannelItem, subscribed: Boolean) {
        if (subscribed) {
            subscribedChannelDao.upsert(channel.toSubscribedEntity(System.currentTimeMillis()))
        } else {
            subscribedChannelDao.delete(channel.id)
        }
    }

    override suspend fun setLiked(video: VideoItem, liked: Boolean) {
        if (liked) {
            savedPlaylistDao.upsert(video.toSavedPlaylistEntity(PlaylistType.LIKED, System.currentTimeMillis()))
        } else {
            savedPlaylistDao.delete(video.id, PlaylistType.LIKED)
        }
    }

    override suspend fun setWatchLater(video: VideoItem, saved: Boolean) {
        if (saved) {
            savedPlaylistDao.upsert(video.toSavedPlaylistEntity(PlaylistType.WATCH_LATER, System.currentTimeMillis()))
        } else {
            savedPlaylistDao.delete(video.id, PlaylistType.WATCH_LATER)
        }
    }

    override suspend fun recordWatched(video: VideoItem) {
        val existing: WatchHistoryEntity? = watchHistoryDao.getById(video.id)
        val entry = video.toWatchHistoryEntity(
            lastPlaybackPositionMs = existing?.lastPlaybackPositionMs ?: 0L,
            totalDurationMs = existing?.totalDurationMs?.takeIf { it > 0L } ?: video.durationMs,
            watchedAtTimestamp = System.currentTimeMillis()
        )
        watchHistoryDao.upsert(entry)
    }

    override suspend fun updateWatchProgress(
        video: VideoItem,
        positionMs: Long,
        totalDurationMs: Long
    ) {
        val existing = watchHistoryDao.getById(video.id)
        if (existing == null) {
            watchHistoryDao.upsert(
                video.toWatchHistoryEntity(
                    lastPlaybackPositionMs = positionMs,
                    totalDurationMs = totalDurationMs,
                    watchedAtTimestamp = System.currentTimeMillis()
                )
            )
        } else {
            watchHistoryDao.updateProgress(
                videoId = video.id,
                positionMs = positionMs.coerceAtLeast(0L),
                totalDurationMs = totalDurationMs,
                watchedAtTimestamp = System.currentTimeMillis()
            )
        }
    }

    override suspend fun addSearchQuery(query: String) {
        searchHistoryDao.upsert(
            SearchHistoryEntity(
                query = query.trim(),
                searchedAtTimestamp = System.currentTimeMillis()
            )
        )
    }

    override suspend fun removeSearchQuery(query: String) {
        searchHistoryDao.delete(query)
    }
}
