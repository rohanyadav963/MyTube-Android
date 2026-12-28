package com.mytube.copy

import androidx.media3.common.Player
import com.mytube.copy.data.repository.MockYouTubeRepositoryImpl
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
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
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeEngine: FakePlayerEngine
    private lateinit var libraryStore: UserLibraryStore
    private lateinit var repository: MockYouTubeRepositoryImpl
    private lateinit var viewModel: PlayerViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeEngine = FakePlayerEngine()
        libraryStore = UserLibraryStore()
        repository = MockYouTubeRepositoryImpl()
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
        assertTrue(libraryStore.state.value.watchHistory.any { it.id == video.id })
        assertTrue(viewModel.uiState.value.relatedVideos.isNotEmpty())
        assertTrue(viewModel.uiState.value.comments.isNotEmpty())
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
        viewModel.postComment("Awesome Phase 1 build!")
        advanceUntilIdle()
        assertEquals("Awesome Phase 1 build!", viewModel.uiState.value.comments.first().text)
    }

    @Test
    fun `http 403 error triggers automatic stream re-sniff and restores position`() = runTest(testDispatcher) {
        val video = repository.getHomeFeed(FeedCategory.ALL).first()
        viewModel.playVideo(video)
        testDispatcher.scheduler.advanceTimeBy(1_000)
        testDispatcher.scheduler.runCurrent()

        assertEquals(1, fakeEngine.loadCount)
        fakeEngine.seekTo(22_000L)
        fakeEngine.emitHttp403()
        testDispatcher.scheduler.advanceTimeBy(1_000)
        testDispatcher.scheduler.runCurrent()

        assertEquals(2, fakeEngine.loadCount)
        assertEquals(22_000L, fakeEngine.lastSeekMs)
        viewModel.dismiss()
    }

    private class FakePlayerEngine : PlayerEngine {
        override val media3Player: Player? = null
        var loadedVideo: VideoItem? = null
        var loadCount: Int = 0
        var lastSeekMs: Long = 0L
        var speed: Float = 1.0f
        var maxHeight: Int? = null
        var stopped: Boolean = false
        private var currentSnap = PlaybackEventSnapshot()
        private var callback: ((PlaybackEventSnapshot) -> Unit)? = null

        fun emitHttp403() {
            callback?.invoke(currentSnap.copy(isPlaying = false, isHttp403 = true))
        }

        override fun setListener(onEvent: (PlaybackEventSnapshot) -> Unit) {
            callback = onEvent
        }

        override fun load(video: VideoItem, streamData: StreamData, autoPlay: Boolean) {
            loadedVideo = video
            loadCount++
            stopped = false
            currentSnap = PlaybackEventSnapshot(isPlaying = autoPlay, durationMs = 60_000L)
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
            currentSnap = currentSnap.copy(currentPositionMs = (currentSnap.currentPositionMs + deltaMs).coerceAtLeast(0L))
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
