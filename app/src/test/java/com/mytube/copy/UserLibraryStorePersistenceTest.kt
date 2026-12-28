package com.mytube.copy

import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.state.PersistedLibraryData
import com.mytube.copy.ui.state.UserLibraryPersistence
import com.mytube.copy.ui.state.UserLibraryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserLibraryStorePersistenceTest {

    @Test
    fun `persists watch progress, watch later, like, subscription and search history`() {
        val fakePersistence = FakeLibraryPersistence()
        val store = UserLibraryStore(
            persistence = fakePersistence,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        val video = VideoItem(
            id = "vid_15s",
            title = "Caching Test",
            thumbnailUrl = "https://example.com/t.jpg",
            duration = "1:00",
            viewsText = "1K views",
            uploadedAt = "now",
            channelId = "ch_test",
            channelName = "Test Channel",
            channelAvatarUrl = "https://example.com/a.jpg",
            subscriberCount = "50K",
            isLive = false,
            isShort = false,
            description = "desc",
            likeCount = 42L,
            durationMs = 60_000L
        )

        store.recordWatched(video)
        store.updateWatchProgress(video, positionMs = 15_000L, totalDurationMs = 60_000L)
        assertEquals(0.25f, store.state.value.watchProgressByVideoId["vid_15s"] ?: 0f, 0.001f)
        assertEquals(15_000L, store.getLastPlaybackPositionMs("vid_15s"))
        assertEquals(15_000L, fakePersistence.lastProgressMs)

        assertTrue(store.toggleWatchLater(video))
        assertTrue(fakePersistence.savedWatchLater.contains("vid_15s"))
        assertFalse(store.toggleWatchLater(video))
        assertFalse(fakePersistence.savedWatchLater.contains("vid_15s"))

        store.toggleLike(video.id, video)
        assertTrue(fakePersistence.savedLikes.contains("vid_15s"))

        store.toggleSubscription("ch_test")
        assertTrue(fakePersistence.savedSubscriptions.contains("ch_test"))

        store.addSearchQuery("Room offline first")
        assertTrue(fakePersistence.savedSearches.contains("Room offline first"))
        assertEquals(0, UserLibraryStore().state.value.subscribedChannelIds.size)
        assertEquals(0, UserLibraryStore().state.value.recentSearches.size)
    }

    private class FakeLibraryPersistence : UserLibraryPersistence {
        private val flow = MutableStateFlow(PersistedLibraryData())
        var lastProgressMs = 0L
        val savedWatchLater = mutableSetOf<String>()
        val savedLikes = mutableSetOf<String>()
        val savedSubscriptions = mutableSetOf<String>()
        val savedSearches = mutableListOf<String>()

        override fun observeAll(): Flow<PersistedLibraryData> = flow
        override suspend fun setSubscribed(channel: ChannelItem, subscribed: Boolean) {
            if (subscribed) savedSubscriptions.add(channel.id) else savedSubscriptions.remove(channel.id)
        }
        override suspend fun setLiked(video: VideoItem, liked: Boolean) {
            if (liked) savedLikes.add(video.id) else savedLikes.remove(video.id)
        }
        override suspend fun setWatchLater(video: VideoItem, saved: Boolean) {
            if (saved) savedWatchLater.add(video.id) else savedWatchLater.remove(video.id)
        }
        override suspend fun recordWatched(video: VideoItem) = Unit
        override suspend fun updateWatchProgress(video: VideoItem, positionMs: Long, totalDurationMs: Long) {
            lastProgressMs = positionMs
        }
        override suspend fun addSearchQuery(query: String) {
            savedSearches.add(query)
        }
        override suspend fun removeSearchQuery(query: String) {
            savedSearches.remove(query)
        }
    }
}
