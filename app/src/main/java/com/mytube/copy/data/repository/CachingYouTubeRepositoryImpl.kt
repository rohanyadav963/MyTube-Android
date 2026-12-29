package com.mytube.copy.data.repository

import com.mytube.copy.data.local.dao.CachedVideoDao
import com.mytube.copy.data.local.mapper.toCachedEntity
import com.mytube.copy.data.local.mapper.toDomain
import com.mytube.copy.di.RemoteDataSource
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stale-While-Revalidate repository wrapping the remote/mock data source with Room.
 * Emits cached Room items immediately (0ms network wait) while background refreshes
 * update SQLite seamlessly inside a transaction to avoid UI flicker.
 */
@Singleton
class CachingYouTubeRepositoryImpl @Inject constructor(
    @RemoteDataSource private val remoteRepository: YouTubeRepository,
    private val cachedVideoDao: CachedVideoDao
) : YouTubeRepository {

    override fun observeHomeFeed(category: String): Flow<List<VideoItem>> {
        return cachedVideoDao.observeByCategory(category)
            .map { entities -> entities.map { it.toDomain() } }
            .distinctUntilChanged()
    }

    override suspend fun refreshHomeFeed(category: String) {
        val freshVideos = remoteRepository.getHomeFeed(category)
        val now = System.currentTimeMillis()
        val entities = freshVideos.mapIndexed { index, item ->
            item.toCachedEntity(
                feedCategory = category,
                positionIndex = index,
                cachedAtTimestamp = now
            )
        }
        // Only rewrite Room rows when payload changed, eliminating needless recompositions.
        val existingIds = cachedVideoDao.getByCategory(category).map { it.videoId to it.title }
        val freshIds = freshVideos.map { it.id to it.title }
        if (existingIds != freshIds || existingIds.isEmpty()) {
            cachedVideoDao.replaceCategory(category, entities)
            cachedVideoDao.pruneToLatest(MAX_CACHED_HOME_VIDEOS)
        }
    }

    override suspend fun getHomeFeed(category: String): List<VideoItem> {
        val cached = cachedVideoDao.getByCategory(category)
        if (cached.isNotEmpty()) {
            return cached.map { it.toDomain() }
        }
        val fresh = remoteRepository.getHomeFeed(category)
        val now = System.currentTimeMillis()
        cachedVideoDao.replaceCategory(
            category,
            fresh.mapIndexed { index, item ->
                item.toCachedEntity(
                    feedCategory = category,
                    positionIndex = index,
                    cachedAtTimestamp = now
                )
            }
        )
        cachedVideoDao.pruneToLatest(MAX_CACHED_HOME_VIDEOS)
        return fresh
    }

    override suspend fun loadMoreHomeFeed(category: String): List<VideoItem> {
        val existing = cachedVideoDao.getByCategory(category)
        val existingIds = existing.mapTo(HashSet()) { it.videoId }
        val freshPage = remoteRepository.loadMoreHomeFeed(category)
            .filterNot { it.id in existingIds }
        if (freshPage.isEmpty()) return emptyList()

        val startPos = cachedVideoDao.getMaxPositionIndex(category) + 1
        val now = System.currentTimeMillis()
        val entities = freshPage.mapIndexed { offset, item ->
            item.toCachedEntity(
                feedCategory = category,
                positionIndex = startPos + offset,
                cachedAtTimestamp = now
            )
        }
        cachedVideoDao.insertAll(entities)
        cachedVideoDao.pruneToLatest(MAX_CACHED_HOME_VIDEOS)
        return freshPage
    }

    override suspend fun searchVideos(query: String): List<VideoItem> {
        return remoteRepository.searchVideos(query)
    }

    override suspend fun loadMoreSearchResults(query: String): List<VideoItem> {
        return remoteRepository.loadMoreSearchResults(query)
    }

    override suspend fun clearHomeCache() {
        cachedVideoDao.clearAll()
    }

    override suspend fun getRelatedVideos(videoId: String): List<VideoItem> {
        return remoteRepository.getRelatedVideos(videoId)
    }

    override suspend fun loadMoreRelatedVideos(videoId: String): List<VideoItem> {
        return remoteRepository.loadMoreRelatedVideos(videoId)
    }

    override suspend fun getComments(videoId: String): List<CommentItem> {
        return remoteRepository.getComments(videoId)
    }

    override suspend fun getStreamData(videoId: String): StreamData {
        return remoteRepository.getStreamData(videoId)
    }

    override suspend fun getChannels(): List<ChannelItem> {
        return remoteRepository.getChannels()
    }

    override fun resetConnectionPool() {
        remoteRepository.resetConnectionPool()
    }

    companion object {
        const val MAX_CACHED_HOME_VIDEOS = 100
    }
}
