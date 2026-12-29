package com.mytube.copy

import androidx.media3.common.Player
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import com.mytube.copy.ui.player.PlaybackEventSnapshot
import com.mytube.copy.ui.player.PlayerEngine
import com.mytube.copy.ui.player.PlayerViewModel
import com.mytube.copy.ui.state.UserLibraryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    @get:Rule
    val globalTimeout: Timeout = Timeout(10, TimeUnit.SECONDS)

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeEngine: FakePlayerEngine
    private lateinit var libraryStore: UserLibraryStore
    private lateinit var repository: FakeYouTubeRepository
    private lateinit var viewModel: PlayerViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeEngine = FakePlayerEngine()
        libraryStore = UserLibraryStore()
        repository = FakeYouTubeRepository()
        viewModel = PlayerViewModel(repository, libraryStore, fakeEngine)
    }

    @After
    fun tearDown() {
        viewModel.dismiss()
        Dispatchers.resetMain()
    }

    @Test
    fun `playing video expands overlay, loads stream, and records history`() = runTest(testDispatcher) {
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(1_000)
        testDispatcher.scheduler.runCurrent()

        assertEquals(PlayerState.EXPANDED, viewModel.uiState.value.playerState)
        assertEquals(video.id, viewModel.uiState.value.currentVideo?.id)
        assertEquals(video.id, fakeEngine.loadedVideo?.id)
        assertFalse(viewModel.uiState.value.useIFrameFallback)
        assertTrue(libraryStore.state.value.watchHistory.any { it.id == video.id })
        assertTrue(viewModel.uiState.value.relatedVideos.isNotEmpty())
        assertTrue(viewModel.uiState.value.comments.isNotEmpty())
        viewModel.dismiss()
    }

    @Test
    fun `restricted stream signals immediate IFrame fallback`() = runTest(testDispatcher) {
        repository.forceIFrameFallback = true
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()

        assertTrue(viewModel.uiState.value.useIFrameFallback)
        assertEquals(0, fakeEngine.loadCount)
        viewModel.dismiss()
    }

    @Test
    fun `eight second startup watchdog activates IFrame fallback`() = runTest(testDispatcher) {
        assertEquals(8_000L, PlayerViewModel.IFRAME_WATCHDOG_TIMEOUT_MS)
        assertEquals(6_000L, PlayerViewModel.MID_PLAYBACK_STALL_TIMEOUT_MS)
        assertEquals(4, PlayerViewModel.MAX_STREAM_RECOVERY_ATTEMPTS)
        assertEquals(10_000L, PlayerViewModel.RECOVERY_RESET_ADVANCE_MS)

        fakeEngine.stayStalledOnLoad = true
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(4_000)
        testDispatcher.scheduler.runCurrent()
        assertFalse(viewModel.uiState.value.useIFrameFallback)

        testDispatcher.scheduler.advanceTimeBy(PlayerViewModel.IFRAME_WATCHDOG_TIMEOUT_MS)
        testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.uiState.value.useIFrameFallback)
        assertTrue(fakeEngine.stopped)
        viewModel.dismiss()
    }

    @Test
    fun `long press 2x temporarily overrides speed and restores on release`() = runTest(testDispatcher) {
        viewModel.setPlaybackSpeed(1.25f)
        assertEquals(1.25f, fakeEngine.speed, 0.001f)

        viewModel.setTempFastForward(true)
        assertTrue(viewModel.uiState.value.isTempFastSpeed)
        assertEquals(2.0f, fakeEngine.speed, 0.001f)

        viewModel.setTempFastForward(false)
        assertFalse(viewModel.uiState.value.isTempFastSpeed)
        assertEquals(1.25f, fakeEngine.speed, 0.001f)
    }

    @Test
    fun `minimize, pip, and dismiss transition player state accurately`() = runTest(testDispatcher) {
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(1_000)
        testDispatcher.scheduler.runCurrent()

        viewModel.minimize()
        assertEquals(PlayerState.MINIMIZED, viewModel.uiState.value.playerState)

        viewModel.onPipModeChanged(true)
        assertEquals(PlayerState.PIP, viewModel.uiState.value.playerState)

        viewModel.onPipModeChanged(false)
        assertEquals(PlayerState.EXPANDED, viewModel.uiState.value.playerState)

        viewModel.dismiss()
        assertEquals(PlayerState.HIDDEN, viewModel.uiState.value.playerState)
        assertNull(viewModel.uiState.value.currentVideo)
        assertTrue(fakeEngine.stopped)
    }

    @Test
    fun `quality selection applies max video height constraint`() = runTest(testDispatcher) {
        viewModel.selectQuality("720p")
        assertEquals(720, fakeEngine.maxHeight)

        viewModel.selectQuality("Auto")
        assertNull(fakeEngine.maxHeight)
    }

    @Test
    fun `posting comment prepends comment to active thread`() = runTest(testDispatcher) {
        viewModel.postComment("Clean v3.2.2 build!")
        advanceUntilIdle()
        assertEquals("Clean v3.2.2 build!", viewModel.uiState.value.comments.first().text)
    }

    @Test
    fun `mid-playback 403 evicts connection pool, refreshes at lastKnownPositionMs, resets after 10s, and falls back after 4 failures`() = runTest(testDispatcher) {
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()

        assertEquals(1, fakeEngine.loadCount)
        fakeEngine.seekTo(300_000L) // 5 minutes into lecture
        fakeEngine.emitHttp403()
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()

        assertEquals(1, repository.resetPoolCount)
        assertEquals(2, fakeEngine.loadCount)
        assertEquals(300_000L, fakeEngine.lastSeekMs)
        assertFalse(viewModel.uiState.value.useIFrameFallback)

        // Advance playback by 12s while playing -> resets recovery budget for unlimited watch time
        fakeEngine.seekTo(312_000L)
        fakeEngine.play()
        fakeEngine.emitHttp403()
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()
        assertEquals(2, repository.resetPoolCount)
        assertEquals(3, fakeEngine.loadCount)
        assertEquals(312_000L, fakeEngine.lastSeekMs)
        assertFalse(viewModel.uiState.value.useIFrameFallback)

        // Exhaust all 4 burst retries without advancing -> clean IFrame fallback
        repeat(PlayerViewModel.MAX_STREAM_RECOVERY_ATTEMPTS) {
            fakeEngine.emitHttp403()
            testDispatcher.scheduler.advanceTimeBy(500)
            testDispatcher.scheduler.runCurrent()
        }
        assertTrue(viewModel.uiState.value.useIFrameFallback)
        viewModel.dismiss()
    }

    @Test
    fun `transient network error waits and auto-resumes when connectivity returns`() = runTest(testDispatcher) {
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()

        fakeEngine.seekTo(90_000L)
        fakeEngine.emitNetworkError()
        testDispatcher.scheduler.advanceTimeBy(2_000)
        testDispatcher.scheduler.runCurrent()
        // Should NOT fall back while waiting for Wi-Fi / 5G reconnection
        assertFalse(viewModel.uiState.value.useIFrameFallback)
        assertEquals("Waiting for network…", viewModel.uiState.value.errorMessage)

        viewModel.onNetworkRestoredForTest()
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, repository.resetPoolCount)
        assertEquals(2, fakeEngine.loadCount)
        assertEquals(90_000L, fakeEngine.lastSeekMs)
        viewModel.dismiss()
    }

    @Test
    fun `re-opening same video after dismiss cleanly expands and resets fallback state`() = runTest(testDispatcher) {
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()
        assertEquals(PlayerState.EXPANDED, viewModel.uiState.value.playerState)

        // Exhaust refresh attempts to trigger fallback, then dismiss completely
        repeat(PlayerViewModel.MAX_STREAM_RECOVERY_ATTEMPTS + 1) {
            fakeEngine.emitHttp403()
            testDispatcher.scheduler.advanceTimeBy(500)
            testDispatcher.scheduler.runCurrent()
        }
        assertTrue(viewModel.uiState.value.useIFrameFallback)
        viewModel.dismiss()
        assertEquals(PlayerState.HIDDEN, viewModel.uiState.value.playerState)

        // Tapping the EXACT same video card must re-open EXPANDED with clean reset state
        val loadsBeforeReopen = fakeEngine.loadCount
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(500)
        testDispatcher.scheduler.runCurrent()
        assertEquals(PlayerState.EXPANDED, viewModel.uiState.value.playerState)
        assertEquals(video.id, viewModel.uiState.value.currentVideo?.id)
        assertFalse(viewModel.uiState.value.useIFrameFallback)
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals(loadsBeforeReopen + 1, fakeEngine.loadCount)
        viewModel.dismiss()
    }

    private class FakeYouTubeRepository : YouTubeRepository {
        var forceIFrameFallback: Boolean = false
        var resetPoolCount: Int = 0

        override fun resetConnectionPool() {
            resetPoolCount++
        }

        private val sampleVideos = listOf(
            VideoItem(
                id = "dQw4w9WgXcQ",
                title = "Sample Video 1",
                thumbnailUrl = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg",
                duration = "3:33",
                viewsText = "1.5B views",
                uploadedAt = "2009",
                channelId = "ch_1",
                channelName = "Sample Channel",
                channelAvatarUrl = "",
                subscriberCount = "4M subscribers",
                isLive = false,
                isShort = false,
                description = "Description",
                likeCount = 100L
            ),
            VideoItem(
                id = "kJQP7kiw5Fk",
                title = "Sample Video 2",
                thumbnailUrl = "https://i.ytimg.com/vi/kJQP7kiw5Fk/hq720.jpg",
                duration = "4:41",
                viewsText = "8.5B views",
                uploadedAt = "2017",
                channelId = "ch_2",
                channelName = "Music Channel",
                channelAvatarUrl = "",
                subscriberCount = "30M subscribers",
                isLive = false,
                isShort = false,
                description = "Music description",
                likeCount = 200L
            )
        )

        private val sampleComments = listOf(
            CommentItem(
                id = "c1",
                authorName = "Alice",
                authorAvatarUrl = "",
                text = "Great video!",
                timeAgo = "1 day ago",
                likeCount = 12,
                replyCount = 0
            )
        )

        override suspend fun getHomeFeed(category: String): List<VideoItem> = sampleVideos
        override suspend fun searchVideos(query: String): List<VideoItem> = sampleVideos
        override suspend fun getRelatedVideos(videoId: String): List<VideoItem> =
            sampleVideos.filterNot { it.id == videoId }
        override suspend fun getComments(videoId: String): List<CommentItem> = sampleComments
        override suspend fun getStreamData(videoId: String): StreamData = StreamData(
            videoId = videoId,
            videoUrl = "https://example.com/video.mp4",
            audioUrl = "https://example.com/audio.m4a",
            qualities = listOf("Auto", "1080p", "720p"),
            captionsAvailable = true,
            relatedVideos = sampleVideos.filterNot { it.id == videoId },
            comments = sampleComments,
            useIFrameFallback = forceIFrameFallback
        )
        override suspend fun getChannels(): List<ChannelItem> = emptyList()
    }

    private class FakePlayerEngine : PlayerEngine {
        override val media3Player: Player? = null
        var loadedVideo: VideoItem? = null
        var loadCount: Int = 0
        var lastSeekMs: Long = 0L
        var speed: Float = 1.0f
        var maxHeight: Int? = null
        var stopped: Boolean = false
        var stayStalledOnLoad: Boolean = false
        private var currentSnap = PlaybackEventSnapshot()
        private var callback: ((PlaybackEventSnapshot) -> Unit)? = null

        fun emitHttp403() {
            callback?.invoke(currentSnap.copy(isPlaying = false, isHttp403 = true))
        }

        fun emitNetworkError() {
            callback?.invoke(currentSnap.copy(isPlaying = false, isNetworkError = true, isPlaybackError = true))
        }

        override fun setListener(onEvent: (PlaybackEventSnapshot) -> Unit) {
            callback = onEvent
        }

        override fun load(video: VideoItem, streamData: StreamData, autoPlay: Boolean) {
            loadedVideo = video
            loadCount++
            stopped = false
            currentSnap = if (stayStalledOnLoad) {
                PlaybackEventSnapshot(isPlaying = false, isBuffering = true, durationMs = 0L)
            } else {
                PlaybackEventSnapshot(isPlaying = autoPlay, durationMs = 60_000L)
            }
            callback?.invoke(currentSnap)
        }

        override fun play() {
            currentSnap = currentSnap.copy(isPlaying = true)
            callback?.invoke(currentSnap)
        }

        override fun pause() {
            currentSnap = currentSnap.copy(isPlaying = false)
            callback?.invoke(currentSnap)
        }

        override fun seekTo(positionMs: Long) {
            lastSeekMs = positionMs
            currentSnap = currentSnap.copy(currentPositionMs = positionMs)
            callback?.invoke(currentSnap)
        }

        override fun seekBy(deltaMs: Long) {
            currentSnap = currentSnap.copy(
                currentPositionMs = (currentSnap.currentPositionMs + deltaMs).coerceAtLeast(0L)
            )
        }

        override fun setPlaybackSpeed(speed: Float) {
            this.speed = speed
        }

        override fun setMaxVideoHeight(maxHeightPx: Int?) {
            this.maxHeight = maxHeightPx
        }

        override fun setCaptionsEnabled(enabled: Boolean) = Unit

        override fun stopAndClear() {
            stopped = true
            loadedVideo = null
            currentSnap = PlaybackEventSnapshot()
        }

        override fun snapshot(): PlaybackEventSnapshot = currentSnap

        override fun release() = Unit
    }
}
