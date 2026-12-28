package com.mytube.copy

import com.mytube.copy.data.repository.MockYouTubeRepositoryImpl
import com.mytube.copy.domain.model.FeedCategory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MockYouTubeRepositoryTest {

    private val repository = MockYouTubeRepositoryImpl()

    @Test
    fun `home feed returns at least 20 mock videos`() = runTest {
        val all = repository.getHomeFeed(FeedCategory.ALL)
        assertTrue("Expected 20+ mock videos, got ${all.size}", all.size >= 20)
    }

    @Test
    fun `live filter returns only live videos`() = runTest {
        val live = repository.getHomeFeed(FeedCategory.LIVE)
        assertTrue(live.isNotEmpty())
        assertTrue(live.all { it.isLive })
    }

    @Test
    fun `recently uploaded sorts descending by timestamp`() = runTest {
        val recent = repository.getHomeFeed(FeedCategory.RECENTLY_UPLOADED)
        assertTrue(recent.size >= 20)
        for (i in 0 until recent.lastIndex) {
            assertTrue(recent[i].publishedTimestamp >= recent[i + 1].publishedTimestamp)
        }
    }

    @Test
    fun `search matches title and channel name`() = runTest {
        val results = repository.searchVideos("Compose")
        assertTrue(results.isNotEmpty())
        assertTrue(results.any { it.title.contains("Compose", ignoreCase = true) })
    }

    @Test
    fun `related videos exclude current video and prioritize same category`() = runTest {
        val all = repository.getHomeFeed(FeedCategory.ALL)
        val target = all.first { it.category == FeedCategory.TECH }
        val related = repository.getRelatedVideos(target.id)
        assertFalse(related.any { it.id == target.id })
        assertEquals(target.category, related.first().category)
    }

    @Test
    fun `stream data provides valid https url and qualities`() = runTest {
        val stream = repository.getStreamData("vid_01")
        assertEquals("vid_01", stream.videoId)
        assertTrue(stream.videoUrl.startsWith("https://"))
        assertTrue(stream.qualities.contains("1080p"))
        assertNotNull(repository.getComments("vid_01").firstOrNull())
    }
}
