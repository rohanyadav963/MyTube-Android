package com.mytube.copy.data.repository

import com.mytube.copy.data.local.MockCatalogData
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MockYouTubeRepositoryImpl @Inject constructor() : YouTubeRepository {

    override suspend fun getHomeFeed(category: String): List<VideoItem> {
        // Short realistic latency so shimmer skeletons display smoothly on initial load.
        delay(320)
        return when (category) {
            FeedCategory.ALL -> MockCatalogData.videos
            FeedCategory.RECENTLY_UPLOADED -> MockCatalogData.videos.sortedByDescending { it.publishedTimestamp }
            FeedCategory.LIVE -> MockCatalogData.videos.filter { it.isLive }
            else -> MockCatalogData.videos.filter {
                it.category.equals(category, ignoreCase = true)
            }
        }
    }

    override suspend fun searchVideos(query: String): List<VideoItem> {
        delay(150)
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return MockCatalogData.videos.filter { video ->
            video.title.contains(trimmed, ignoreCase = true) ||
                video.channelName.contains(trimmed, ignoreCase = true) ||
                video.category.contains(trimmed, ignoreCase = true) ||
                video.description.contains(trimmed, ignoreCase = true)
        }
    }

    override suspend fun getRelatedVideos(videoId: String): List<VideoItem> {
        delay(120)
        val current = MockCatalogData.videos.firstOrNull { it.id == videoId }
        return MockCatalogData.videos
            .filter { it.id != videoId }
            .sortedByDescending { if (current != null && it.category == current.category) 1 else 0 }
    }

    override suspend fun getComments(videoId: String): List<CommentItem> {
        delay(180)
        return MockCatalogData.commentsFor(videoId)
    }

    override suspend fun getStreamData(videoId: String): StreamData {
        delay(80)
        return MockCatalogData.streamFor(videoId)
    }

    override suspend fun getChannels(): List<ChannelItem> {
        return MockCatalogData.channels
    }
}
