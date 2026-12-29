package com.mytube.copy

import com.mytube.copy.data.repository.NewPipeYouTubeRepositoryImpl
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewPipeHelpersTest {

    @Test
    fun extractVideoId_handlesWatchShortAndShortsUrls() {
        assertEquals("dQw4w9WgXcQ", NewPipeYouTubeRepositoryImpl.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("kJQP7kiw5Fk", NewPipeYouTubeRepositoryImpl.extractVideoId("https://youtu.be/kJQP7kiw5Fk?t=10"))
        assertEquals("AbCdEf12345", NewPipeYouTubeRepositoryImpl.extractVideoId("https://youtube.com/shorts/AbCdEf12345"))
        assertNull(NewPipeYouTubeRepositoryImpl.extractVideoId("https://www.youtube.com/channel/UC123"))
        assertNull(NewPipeYouTubeRepositoryImpl.extractVideoId(null))
    }

    @Test
    fun formatDuration_formatsSecondsMinutesAndHours() {
        assertEquals("", NewPipeYouTubeRepositoryImpl.formatDuration(0L))
        assertEquals("3:33", NewPipeYouTubeRepositoryImpl.formatDuration(213L))
        assertEquals("1:02:05", NewPipeYouTubeRepositoryImpl.formatDuration(3725L))
    }

    @Test
    fun formatViews_andSubscribers_formatCompactly() {
        assertEquals("Watching live", NewPipeYouTubeRepositoryImpl.formatViews(1200L, isLive = true))
        assertEquals("1.5B views", NewPipeYouTubeRepositoryImpl.formatViews(1_500_000_000L, isLive = false))
        assertEquals("2.3M views", NewPipeYouTubeRepositoryImpl.formatViews(2_300_000L, isLive = false))
        assertEquals("14.2K views", NewPipeYouTubeRepositoryImpl.formatViews(14_200L, isLive = false))
        assertEquals("1.2M subscribers", NewPipeYouTubeRepositoryImpl.formatSubscriberCount(1_200_000L))
        assertEquals("", NewPipeYouTubeRepositoryImpl.formatSubscriberCount(-1L))
    }

    @Test
    fun curatedCategories_andMergeShuffle_focusOnTechAiCybersecurity() {
        assertEquals(
            listOf("All", "AI & LLMs", "Cybersecurity", "Programming", "Tech News", "Tech Podcasts"),
            FeedCategory.homeCategories
        )
        assertEquals(3, NewPipeYouTubeRepositoryImpl.queriesForCategory(FeedCategory.ALL).size)

        val v1 = VideoItem("vid_1", "AI News", "", "10:00", "", "", "c1", "Ch1", "", "", false, false, "", 0L)
        val v2 = VideoItem("vid_2", "Cybersecurity Lab", "", "15:00", "", "", "c2", "Ch2", "", "", false, false, "", 0L)
        val v3 = VideoItem("vid_3", "System Design", "", "20:00", "", "", "c3", "Ch3", "", "", false, false, "", 0L)
        val dup = v1.copy(title = "Duplicate AI News")

        val mergedA = NewPipeYouTubeRepositoryImpl.mergeAndShuffleDeterministically(
            listOf(listOf(v1, v2), listOf(dup, v3)),
            seed = 42L
        )
        val mergedB = NewPipeYouTubeRepositoryImpl.mergeAndShuffleDeterministically(
            listOf(listOf(v1, v2), listOf(dup, v3)),
            seed = 42L
        )
        assertEquals(3, mergedA.size)
        assertEquals(mergedA.map { it.id }, mergedB.map { it.id })
        assertTrue(mergedA.any { it.id == "vid_2" })
    }
}
