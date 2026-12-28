package com.mytube.copy.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import com.mytube.copy.ui.state.UserLibraryStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val repository: YouTubeRepository,
    val libraryStore: UserLibraryStore,
    private val playerEngine: PlayerEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val libraryState = libraryStore.state
    val media3Player: Player? get() = playerEngine.media3Player

    private val historyStack = ArrayDeque<VideoItem>()
    private var loadJob: Job? = null
    private var progressJob: Job? = null
    private var lastSavedProgress = -1f

    init {
        playerEngine.setListener { event ->
            _uiState.update { state ->
                state.copy(
                    isPlaying = event.isPlaying,
                    isBuffering = event.isBuffering,
                    durationMs = if (event.durationMs > 0L) event.durationMs else state.durationMs,
                    currentPositionMs = event.currentPositionMs,
                    bufferedPositionMs = event.bufferedPositionMs,
                    errorMessage = event.errorMessage
                )
            }
            if (event.isPlaying) {
                startProgressTicker()
            } else {
                progressJob?.cancel()
            }
            if (event.ended && _uiState.value.autoplayEnabled && _uiState.value.playerState != PlayerState.HIDDEN) {
                playNext()
            }
        }
    }

    fun playVideo(video: VideoItem, pushToBackStack: Boolean = true) {
        val current = _uiState.value.currentVideo
        if (current != null && current.id == video.id && _uiState.value.playerState != PlayerState.HIDDEN) {
            expand()
            return
        }
        if (pushToBackStack && current != null && current.id != video.id) {
            historyStack.addLast(current)
            if (historyStack.size > 25) historyStack.removeFirst()
        }

        lastSavedProgress = -1f
        libraryStore.recordWatched(video)

        _uiState.update {
            it.copy(
                playerState = PlayerState.EXPANDED,
                currentVideo = video,
                streamData = null,
                relatedVideos = emptyList(),
                comments = emptyList(),
                isPlaying = false,
                isBuffering = true,
                currentPositionMs = 0L,
                bufferedPositionMs = 0L,
                durationMs = video.durationMs,
                isTempFastSpeed = false,
                canPlayPrevious = historyStack.isNotEmpty(),
                errorMessage = null
            )
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val streamDeferred = async { repository.getStreamData(video.id) }
                val relatedDeferred = async { repository.getRelatedVideos(video.id) }
                val commentsDeferred = async { repository.getComments(video.id) }

                val stream = streamDeferred.await()
                val related = relatedDeferred.await()
                val comments = commentsDeferred.await()

                _uiState.update {
                    it.copy(
                        streamData = stream,
                        relatedVideos = related,
                        comments = comments,
                        availableQualities = stream.qualities
                    )
                }

                playerEngine.load(video, stream, autoPlay = true)
                playerEngine.setPlaybackSpeed(_uiState.value.playbackSpeed)
                playerEngine.setCaptionsEnabled(_uiState.value.captionsEnabled)
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        errorMessage = t.message ?: "Could not load video stream"
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        if (_uiState.value.isPlaying) {
            playerEngine.pause()
        } else {
            playerEngine.play()
        }
    }

    fun pausePlayback() {
        playerEngine.pause()
    }

    fun seekTo(positionMs: Long) {
        playerEngine.seekTo(positionMs)
        _uiState.update { it.copy(currentPositionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun seekBy(deltaMs: Long) {
        playerEngine.seekBy(deltaMs)
        val snap = playerEngine.snapshot()
        _uiState.update {
            it.copy(
                currentPositionMs = snap.currentPositionMs,
                bufferedPositionMs = snap.bufferedPositionMs
            )
        }
    }

    fun playNext() {
        val next = _uiState.value.relatedVideos.firstOrNull() ?: return
        playVideo(next, pushToBackStack = true)
    }

    fun playPrevious() {
        if (_uiState.value.currentPositionMs > 5_000L || historyStack.isEmpty()) {
            seekTo(0L)
            return
        }
        val prev = historyStack.removeLast()
        _uiState.update { it.copy(canPlayPrevious = historyStack.isNotEmpty()) }
        playVideo(prev, pushToBackStack = false)
    }

    fun toggleAutoplay() {
        _uiState.update { it.copy(autoplayEnabled = !it.autoplayEnabled) }
    }

    fun toggleCaptions() {
        val next = !_uiState.value.captionsEnabled
        _uiState.update { it.copy(captionsEnabled = next) }
        playerEngine.setCaptionsEnabled(next)
    }

    fun selectQuality(quality: String) {
        val maxHeight = when (quality) {
            "1080p" -> 1080
            "720p" -> 720
            "480p" -> 480
            else -> null
        }
        _uiState.update { it.copy(selectedQuality = quality) }
        playerEngine.setMaxVideoHeight(maxHeight)
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(playbackSpeed = speed, isTempFastSpeed = false) }
        playerEngine.setPlaybackSpeed(speed)
    }

    fun setTempFastForward(active: Boolean) {
        if (_uiState.value.isTempFastSpeed == active) return
        _uiState.update { it.copy(isTempFastSpeed = active) }
        playerEngine.setPlaybackSpeed(if (active) 2.0f else _uiState.value.playbackSpeed)
    }

    fun expand() {
        if (_uiState.value.currentVideo != null) {
            _uiState.update { it.copy(playerState = PlayerState.EXPANDED) }
        }
    }

    fun minimize() {
        if (_uiState.value.currentVideo != null) {
            _uiState.update {
                it.copy(
                    playerState = PlayerState.MINIMIZED,
                    isFullscreen = false,
                    isTempFastSpeed = false
                )
            }
            playerEngine.setPlaybackSpeed(_uiState.value.playbackSpeed)
        }
    }

    fun setFullscreen(fullscreen: Boolean) {
        _uiState.update { it.copy(isFullscreen = fullscreen) }
    }

    fun onPipModeChanged(inPip: Boolean) {
        if (_uiState.value.currentVideo == null) return
        _uiState.update {
            it.copy(
                playerState = if (inPip) PlayerState.PIP else PlayerState.EXPANDED,
                isFullscreen = if (inPip) false else it.isFullscreen,
                isTempFastSpeed = false
            )
        }
    }

    fun dismiss() {
        loadJob?.cancel()
        progressJob?.cancel()
        playerEngine.stopAndClear()
        historyStack.clear()
        _uiState.update {
            PlayerUiState(
                autoplayEnabled = it.autoplayEnabled,
                captionsEnabled = it.captionsEnabled,
                playbackSpeed = it.playbackSpeed,
                selectedQuality = it.selectedQuality
            )
        }
    }

    fun toggleSubscription() {
        val channelId = _uiState.value.currentVideo?.channelId ?: return
        libraryStore.toggleSubscription(channelId)
    }

    fun toggleLike() {
        val videoId = _uiState.value.currentVideo?.id ?: return
        libraryStore.toggleLike(videoId)
    }

    fun toggleDislike() {
        val videoId = _uiState.value.currentVideo?.id ?: return
        libraryStore.toggleDislike(videoId)
    }

    fun toggleWatchLater(video: VideoItem): Boolean = libraryStore.toggleWatchLater(video)

    fun hideVideo(videoId: String) {
        libraryStore.hideVideo(videoId)
        _uiState.update { state ->
            state.copy(relatedVideos = state.relatedVideos.filterNot { it.id == videoId })
        }
    }

    fun postComment(text: String) {
        val newComment = CommentItem(
            id = "local_${System.currentTimeMillis()}",
            authorName = "@local_guest",
            authorAvatarUrl = "https://picsum.photos/seed/avatar_guest/120/120",
            text = text,
            timeAgo = "Just now",
            likeCount = 0,
            replyCount = 0
        )
        _uiState.update { it.copy(comments = listOf(newComment) + it.comments) }
    }

    private fun startProgressTicker() {
        if (progressJob?.isActive == true) return
        progressJob = viewModelScope.launch {
            while (_uiState.value.playerState != PlayerState.HIDDEN && _uiState.value.isPlaying) {
                delay(250)
                val current = _uiState.value
                if (current.playerState == PlayerState.HIDDEN || !current.isPlaying) break
                val snap = playerEngine.snapshot()
                _uiState.update {
                    it.copy(
                        currentPositionMs = snap.currentPositionMs,
                        bufferedPositionMs = snap.bufferedPositionMs,
                        durationMs = if (snap.durationMs > 0L) snap.durationMs else it.durationMs
                    )
                }
                val video = current.currentVideo
                if (video != null && !video.isLive && snap.durationMs > 0L) {
                    val progress = snap.currentPositionMs.toFloat() / snap.durationMs.toFloat()
                    if (kotlin.math.abs(progress - lastSavedProgress) >= 0.02f) {
                        lastSavedProgress = progress
                        libraryStore.updateWatchProgress(video.id, progress)
                    }
                }
            }
        }
    }

    override fun onCleared() {
        loadJob?.cancel()
        progressJob?.cancel()
        playerEngine.release()
        super.onCleared()
    }
}
