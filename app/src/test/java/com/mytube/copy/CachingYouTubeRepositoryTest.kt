package com.mytube.copy

import com.mytube.copy.data.local.dao.CachedVideoDao
import com.mytube.copy.data.local.entity.CachedVideoEntity
import com.mytube.copy.data.repository.CachingYouTubeRepositoryImpl
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CachingYouTubeRepositoryTest {

    @Test
    fun `observeHomeFeed emits cached Room videos immediately before refresh`() = runTest {
        val dao = FakeCachedVideoDao()
        val cachedVideo = sampleVideo("cached_1", "Cached Title")
        val remoteVideo = sampleVideo("fresh_1", "Fresh Title")
        val remote = FakeRemoteRepository(listOf(remoteVideo))
        val repo = CachingYouTubeRepositoryImpl(remote, dao)

        // Pre-seed cache simulating cold start after previous session
        dao.replaceCategory(
            FeedCategory.ALL,
            listOf(
                CachedVideoEntity(
                    videoId = cachedVideo.id,
                    category = FeedCategory.ALL,
                    title = cachedVideo.title,
                    thumbnailUrl = cachedVideo.thumbnailUrl,
                    duration = cachedVideo.duration,
                    viewsText = cachedVideo.viewsText,
                    uploadedAt = cachedVideo.uploadedAt,
                    channelId = cachedVideo.channelId,
                    channelName = cachedVideo.channelName,
                    channelAvatarUrl = cachedVideo.channelAvatarUrl,
                    cachedAtTimestamp = 1_000L
                )
            )
        )

        val immediate = repo.observeHomeFeed(FeedCategory.ALL).first()
        assertEquals(listOf("cached_1"), immediate.map { it.id })

        repo.refreshHomeFeed(FeedCategory.ALL)
        val updated = repo.observeHomeFeed(FeedCategory.ALL).first()
        assertEquals(listOf("fresh_1"), updated.map { it.id })
    }

    @Test
    fun `refreshHomeFeed skips redundant Room rewrite when payload is unchanged`() = runTest {
        val dao = FakeCachedVideoDao()
        val remote = FakeRemoteRepository(listOf(sampleVideo("vid_1", "Stable Title")))
        val repo = CachingYouTubeRepositoryImpl(remote, dao)

        repo.refreshHomeFeed(FeedCategory.AI_LLMS)
        assertEquals(1, dao.replaceCount)

        repo.refreshHomeFeed(FeedCategory.AI_LLMS)
        assertEquals(1, dao.replaceCount)
    }

    @Test
    fun `getHomeFeed returns cached data without hitting remote`() = runTest {
        val dao = FakeCachedVideoDao()
        val remote = FakeRemoteRepository(listOf(sampleVideo("vid_1", "Title")))
        val repo = CachingYouTubeRepositoryImpl(remote, dao)

        val firstLoad = repo.getHomeFeed(FeedCategory.ALL)
        assertEquals(1, remote.fetchCalls)
        assertEquals("vid_1", firstLoad.first().id)

        val secondLoad = repo.getHomeFeed(FeedCategory.ALL)
        assertEquals(1, remote.fetchCalls)
        assertTrue(secondLoad.isNotEmpty())
    }

    private fun sampleVideo(id: String, title: String) = VideoItem(
        id = id,
        title = title,
        thumbnailUrl = "https://example.com/thumb.jpg",
        duration = "10:00",
        viewsText = "10K views",
        uploadedAt = "1 hour ago",
        channelId = "ch_1",
        channelName = "Channel 1",
        channelAvatarUrl = "https://example.com/avatar.jpg",
        subscriberCount = "100K",
        isLive = false,
        isShort = false,
        description = "Description",
        likeCount = 500L
    )

    private class FakeCachedVideoDao : CachedVideoDao {
        private val rows = MutableStateFlow<List<CachedVideoEntity>>(emptyList())
        var replaceCount = 0

        override fun observeByCategory(category: String): Flow<List<CachedVideoEntity>> =
            rows.map { list -> list.filter { it.category == category }.sortedBy { it.positionIndex } }

        override suspend fun getByCategory(category: String): List<CachedVideoEntity> =
            rows.value.filter { it.category == category }.sortedBy { it.positionIndex }

        override suspend fun countByCategory(category: String): Int =
            rows.value.count { it.category == category }

        override suspend fun getMaxPositionIndex(category: String): Int =
            rows.value.filter { it.category == category }.maxOfOrNull { it.positionIndex } ?: -1

        override suspend fun deleteByCategory(category: String) {
            rows.value = rows.value.filterNot { it.category == category }
        }

        override suspend fun clearAll() {
            rows.value = emptyList()
        }

        override suspend fun pruneToLatest(maxEntries: Int) {
            val keepIds = rows.value
                .sortedByDescending { it.cachedAtTimestamp }
                .map { it.videoId }
                .distinct()
                .take(maxEntries)
                .toSet()
            rows.value = rows.value.filter { it.videoId in keepIds }
        }

        override suspend fun insertAll(videos: List<CachedVideoEntity>) {
            rows.value = rows.value + videos
        }

        override suspend fun replaceCategory(category: String, videos: List<CachedVideoEntity>) {
            replaceCount++
            super.replaceCategory(category, videos)
        }
    }

    private class FakeRemoteRepository(
        private val items: List<VideoItem>
    ) : YouTubeRepository {
        var fetchCalls = 0
        override suspend fun getHomeFeed(category: String): List<VideoItem> {
            fetchCalls++
            return items
        }
        override suspend fun searchVideos(query: String): List<VideoItem> = items
        override suspend fun getRelatedVideos(videoId: String): List<VideoItem> = items
        override suspend fun getComments(videoId: String): List<CommentItem> = emptyList()
        override suspend fun getStreamData(videoId: String): StreamData =
            StreamData(videoId = videoId, videoUrl = "https://example.com/video.mp4")
    }
}
