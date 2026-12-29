package com.mytube.copy.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.data.network.NetworkConnectivityMonitor
import com.mytube.copy.domain.model.ChannelItem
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel private constructor(
    private val repository: YouTubeRepository,
    val libraryStore: UserLibraryStore,
    private val playerEngine: PlayerEngine,
    private val preferencesManager: UserPreferencesManager?,
    private val networkMonitor: NetworkConnectivityMonitor?,
    @Suppress("UNUSED_PARAMETER") testMarker: Boolean
) : ViewModel() {

    @Inject
    constructor(
        repository: YouTubeRepository,
        libraryStore: UserLibraryStore,
        playerEngine: PlayerEngine,
        preferencesManager: UserPreferencesManager,
        networkMonitor: NetworkConnectivityMonitor
    ) : this(
        repository = repository,
        libraryStore = libraryStore,
        playerEngine = playerEngine,
        preferencesManager = preferencesManager,
        networkMonitor = networkMonitor,
        testMarker = false
    )

    /** Convenience constructor for JVM unit tests without Android DataStore/Connectivity Context. */
    constructor(
        repository: YouTubeRepository,
        libraryStore: UserLibraryStore,
        playerEngine: PlayerEngine
    ) : this(
        repository = repository,
        libraryStore = libraryStore,
        playerEngine = playerEngine,
        preferencesManager = null,
        networkMonitor = null,
        testMarker = true
    )

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val libraryState = libraryStore.state
    val media3Player: Player? get() = playerEngine.media3Player

    private val historyStack = ArrayDeque<VideoItem>()
    private var loadJob: Job? = null
    private var progressJob: Job? = null
    private var recoveryJob: Job? = null
    private var watchdogJob: Job? = null
    private var lastSavedProgressMs = -1L
    private var lastKnownPositionMs = 0L
    private var lastRefreshPositionMs = -1L
    private var streamRecoveryAttempts = 0
    private var stalledDueToNetwork = false

    init {
        preferencesManager?.let { prefs ->
            viewModelScope.launch {
                val initial = prefs.preferencesFlow.first()
                _uiState.update {
                    it.copy(
                        selectedQuality = initial.defaultPlaybackQuality,
                        autoplayEnabled = initial.autoplayEnabled,
                        playbackSpeed = initial.defaultPlaybackSpeed
                    )
                }
                playerEngine.setPlaybackSpeed(initial.defaultPlaybackSpeed)
                playerEngine.setMaxVideoHeight(qualityToMaxHeight(initial.defaultPlaybackQuality))
            }
        }

        // Automatically resume stalled playback as soon as Wi-Fi / 5G connectivity returns.
        networkMonitor?.let { monitor ->
            viewModelScope.launch {
                monitor.isOnlineFlow.collect { isOnline ->
                    if (isOnline && stalledDueToNetwork &&
                        _uiState.value.currentVideo != null &&
                        _uiState.value.playerState != PlayerState.HIDDEN
                    ) {
                        stalledDueToNetwork = false
                        recoverExpiredStream(preferMuxedFallback = false)
                    }
                }
            }
        }

        playerEngine.setListener { event ->
            if (_uiState.value.useIFrameFallback) return@setListener
            if (event.currentPositionMs > 0L) {
                lastKnownPositionMs = event.currentPositionMs
                // Reset recovery budget once playback flows continuously for 10s after a refresh
                // so 2–5+ hour lectures/podcasts can refresh expired URLs unlimited times.
                if (event.isPlaying && lastRefreshPositionMs >= 0L &&
                    event.currentPositionMs >= lastRefreshPositionMs + RECOVERY_RESET_ADVANCE_MS
                ) {
                    streamRecoveryAttempts = 0
                    lastRefreshPositionMs = -1L
                }
            }
            _uiState.update { state ->
                state.copy(
                    isPlaying = event.isPlaying,
                    isBuffering = event.isBuffering,
                    durationMs = if (event.durationMs > 0L) event.durationMs else state.durationMs,
                    currentPositionMs = event.currentPositionMs,
                    bufferedPositionMs = event.bufferedPositionMs,
                    videoAspectRatio = if (event.videoAspectRatio > 0.2f) event.videoAspectRatio else state.videoAspectRatio,
                    errorMessage = event.errorMessage
                )
            }
            if (event.isPlaying && event.currentPositionMs > 500L) {
                stalledDueToNetwork = false
                watchdogJob?.cancel()
            } else if (event.isBuffering && _uiState.value.currentVideo != null) {
                val videoId = _uiState.value.currentVideo!!.id
                startPlaybackWatchdog(
                    videoId = videoId,
                    isMidPlayback = lastKnownPositionMs > 500L
                )
            }
            if (event.isNetworkError) {
                stalledDueToNetwork = true
                _uiState.update {
                    it.copy(
                        isBuffering = true,
                        isPlaying = false,
                        errorMessage = "Waiting for network…"
                    )
                }
                return@setListener
            }
            if (event.isHttp403 || event.isPlaybackError) {
                recoverExpiredStream(preferMuxedFallback = !event.isHttp403)
                return@setListener
            }
            if (event.isPlaying) {
                startProgressTicker()
            } else {
                progressJob?.cancel()
                persistCurrentProgress(force = true)
            }
            if (event.ended && _uiState.value.autoplayEnabled && _uiState.value.playerState != PlayerState.HIDDEN) {
                playNext()
            }
        }
    }

    private fun startPlaybackWatchdog(videoId: String, isMidPlayback: Boolean = false) {
        watchdogJob?.cancel()
        val timeoutMs = if (isMidPlayback) MID_PLAYBACK_STALL_TIMEOUT_MS else IFRAME_WATCHDOG_TIMEOUT_MS
        watchdogJob = viewModelScope.launch {
            val startPos = lastKnownPositionMs
            delay(timeoutMs)
            val state = _uiState.value
            val stuckAtSameSpot = state.currentPositionMs <= startPos + 250L
            if (state.currentVideo?.id == videoId &&
                !state.useIFrameFallback &&
                !state.isPlaying &&
                !stalledDueToNetwork &&
                stuckAtSameSpot
            ) {
                if (isMidPlayback && streamRecoveryAttempts < MAX_STREAM_RECOVERY_ATTEMPTS) {
                    recoverExpiredStream(preferMuxedFallback = false)
                } else {
                    activateIFrameFallback()
                }
            }
        }
    }

    private fun activateIFrameFallback() {
        watchdogJob?.cancel()
        progressJob?.cancel()
        recoveryJob?.cancel()
        stalledDueToNetwork = false
        playerEngine.stopAndClear()
        _uiState.update {
            it.copy(
                useIFrameFallback = true,
                isBuffering = true,
                isPlaying = false,
                currentPositionMs = lastKnownPositionMs.coerceAtLeast(it.currentPositionMs),
                errorMessage = null
            )
        }
    }

    fun onIFrameStateChanged(isPlaying: Boolean, isBuffering: Boolean, ended: Boolean) {
        _uiState.update {
            it.copy(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                errorMessage = null
            )
        }
        if (!isPlaying) {
            persistCurrentProgress(force = true)
        }
        if (ended && _uiState.value.autoplayEnabled && _uiState.value.playerState != PlayerState.HIDDEN) {
            playNext()
        }
    }

    fun onIFrameProgressChanged(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        if (clamped > 0L) lastKnownPositionMs = clamped
        _uiState.update { it.copy(currentPositionMs = clamped) }
        persistCurrentProgress(force = false)
    }

    fun onIFrameDurationChanged(durationMs: Long) {
        if (durationMs > 0L) {
            _uiState.update { it.copy(durationMs = durationMs) }
        }
    }

    /** Exposed for unit tests simulating Wi-Fi / 5G reconnection. */
    internal fun onNetworkRestoredForTest() {
        if (stalledDueToNetwork && _uiState.value.currentVideo != null) {
            stalledDueToNetwork = false
            recoverExpiredStream(preferMuxedFallback = false)
        }
    }

    private fun recoverExpiredStream(preferMuxedFallback: Boolean) {
        val video = _uiState.value.currentVideo ?: return
        val currentStream = _uiState.value.streamData
        val resumeMs = lastKnownPositionMs.takeIf { it > 0L }
            ?: _uiState.value.currentPositionMs.takeIf { it > 0L }
            ?: libraryStore.getLastPlaybackPositionMs(video.id)

        val muxedFallback = currentStream?.fallbackMuxedUrl
        if (preferMuxedFallback &&
            !muxedFallback.isNullOrBlank() &&
            !currentStream.audioUrl.isNullOrBlank()
        ) {
            recoveryJob?.cancel()
            val fallbackStream = currentStream.copy(
                videoUrl = muxedFallback,
                audioUrl = null,
                fallbackMuxedUrl = null
            )
            _uiState.update {
                it.copy(
                    streamData = fallbackStream,
                    isBuffering = true,
                    errorMessage = null
                )
            }
            playerEngine.load(video, fallbackStream, autoPlay = true)
            if (!video.isLive && resumeMs > 1_000L) {
                playerEngine.seekTo(resumeMs)
            }
            startPlaybackWatchdog(video.id, isMidPlayback = resumeMs > 500L)
            return
        }

        // Seamless mid-playback stream refresh (evicts stale HTTP/2 sockets first).
        if (streamRecoveryAttempts < MAX_STREAM_RECOVERY_ATTEMPTS) {
            streamRecoveryAttempts++
            lastRefreshPositionMs = resumeMs
            recoveryJob?.cancel()
            recoveryJob = viewModelScope.launch {
                _uiState.update { it.copy(isBuffering = true, errorMessage = null) }
                try {
                    repository.resetConnectionPool()
                    val freshStream = repository.getStreamData(video.id)
                    if (freshStream.useIFrameFallback) {
                        activateIFrameFallback()
                        return@launch
                    }
                    _uiState.update {
                        it.copy(
                            streamData = freshStream,
                            useIFrameFallback = false,
                            errorMessage = null
                        )
                    }
                    playerEngine.load(video, freshStream, autoPlay = true)
                    if (!video.isLive && resumeMs > 1_000L) {
                        playerEngine.seekTo(resumeMs)
                    }
                    startPlaybackWatchdog(video.id, isMidPlayback = resumeMs > 500L)
                } catch (_: Throwable) {
                    activateIFrameFallback()
                }
            }
            return
        }

        activateIFrameFallback()
    }

    fun playVideo(video: VideoItem, pushToBackStack: Boolean = true) {
        val currentState = _uiState.value
        val current = currentState.currentVideo
        if (current != null &&
            current.id == video.id &&
            currentState.playerState != PlayerState.HIDDEN &&
            currentState.errorMessage == null
        ) {
            _uiState.update {
                it.copy(
                    playerState = PlayerState.EXPANDED,
                    errorMessage = null
                )
            }
            return
        }
        persistCurrentProgress(force = true)
        if (pushToBackStack && current != null && current.id != video.id) {
            historyStack.addLast(current)
            if (historyStack.size > 25) historyStack.removeFirst()
        }

        lastSavedProgressMs = -1L
        lastKnownPositionMs = 0L
        lastRefreshPositionMs = -1L
        streamRecoveryAttempts = 0
        stalledDueToNetwork = false
        loadJob?.cancel()
        progressJob?.cancel()
        recoveryJob?.cancel()
        watchdogJob?.cancel()
        val resumeMs = libraryStore.getLastPlaybackPositionMs(video.id)
        if (!video.isLive && resumeMs > 5_000L) {
            lastKnownPositionMs = resumeMs
        }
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
                isLoadingMoreRelated = false,
                canLoadMoreRelated = true,
                useIFrameFallback = false,
                videoAspectRatio = 16f / 9f,
                errorMessage = null
            )
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                // NewPipeExtractor resolves stream URLs + Up Next + channel avatar together.
                val stream = repository.getStreamData(video.id)
                val enrichedVideo = video.copy(
                    channelAvatarUrl = stream.channelAvatarUrl.ifBlank { video.channelAvatarUrl },
                    subscriberCount = stream.subscriberCount.ifBlank { video.subscriberCount }
                )

                _uiState.update {
                    it.copy(
                        currentVideo = enrichedVideo,
                        streamData = stream,
                        relatedVideos = stream.relatedVideos,
                        comments = stream.comments,
                        availableQualities = stream.qualities,
                        errorMessage = null
                    )
                }

                if (stream.useIFrameFallback) {
                    activateIFrameFallback()
                } else {
                    playerEngine.load(enrichedVideo, stream, autoPlay = true)
                    playerEngine.setPlaybackSpeed(_uiState.value.playbackSpeed)
                    playerEngine.setCaptionsEnabled(_uiState.value.captionsEnabled)
                    playerEngine.setMaxVideoHeight(qualityToMaxHeight(_uiState.value.selectedQuality))
                    startPlaybackWatchdog(video.id)

                    // Resume from Room watch history when saved position is meaningful (>5s and <95%).
                    if (!video.isLive && resumeMs > 5_000L &&
                        (video.durationMs <= 0L || resumeMs < (video.durationMs * 0.95f).toLong())
                    ) {
                        playerEngine.seekTo(resumeMs)
                    }
                }

                val fallbackRelated: kotlinx.coroutines.Deferred<List<VideoItem>>? =
                    if (stream.relatedVideos.isEmpty()) {
                        async<List<VideoItem>> {
                            runCatching { repository.getRelatedVideos(video.id) }.getOrDefault(emptyList())
                        }
                    } else {
                        null
                    }
                val fallbackComments: kotlinx.coroutines.Deferred<List<CommentItem>>? =
                    if (stream.comments.isEmpty()) {
                        async<List<CommentItem>> {
                            runCatching { repository.getComments(video.id) }.getOrDefault(emptyList())
                        }
                    } else {
                        null
                    }

                val resolvedRelated = fallbackRelated?.await().orEmpty()
                val resolvedComments = fallbackComments?.await().orEmpty()
                if (resolvedRelated.isNotEmpty() || resolvedComments.isNotEmpty()) {
                    _uiState.update { state ->
                        if (state.currentVideo?.id != video.id) state
                        else state.copy(
                            relatedVideos = if (state.relatedVideos.isEmpty()) resolvedRelated else state.relatedVideos,
                            comments = if (state.comments.isEmpty()) resolvedComments else state.comments
                        )
                    }
                }
            } catch (_: Throwable) {
                activateIFrameFallback()
            }
        }
    }

    fun togglePlayPause() {
        if (_uiState.value.useIFrameFallback) {
            _uiState.update { it.copy(isPlaying = !it.isPlaying) }
            return
        }
        if (_uiState.value.isPlaying) {
            playerEngine.pause()
            persistCurrentProgress(force = true)
        } else {
            playerEngine.play()
        }
    }

    fun pausePlayback() {
        persistCurrentProgress(force = true)
        if (_uiState.value.useIFrameFallback) {
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            playerEngine.pause()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        playerEngine.seekTo(clamped)
        _uiState.update { it.copy(currentPositionMs = clamped) }
        persistCurrentProgress(force = true)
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
        persistCurrentProgress(force = true)
    }

    fun playNext() {
        val next = _uiState.value.relatedVideos.firstOrNull() ?: return
        playVideo(next, pushToBackStack = true)
    }

    fun loadMoreRelatedVideos() {
        val state = _uiState.value
        val videoId = state.currentVideo?.id ?: return
        if (state.isLoadingMoreRelated || !state.canLoadMoreRelated) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreRelated = true) }
            try {
                val existingIds = _uiState.value.relatedVideos.mapTo(HashSet()) { it.id }
                existingIds.add(videoId)
                val added = repository.loadMoreRelatedVideos(videoId)
                    .filterNot { it.id in existingIds }
                _uiState.update { current ->
                    if (current.currentVideo?.id != videoId) current
                    else current.copy(
                        isLoadingMoreRelated = false,
                        canLoadMoreRelated = added.isNotEmpty(),
                        relatedVideos = current.relatedVideos + added
                    )
                }
            } catch (_: Throwable) {
                _uiState.update { it.copy(isLoadingMoreRelated = false, canLoadMoreRelated = false) }
            }
        }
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
        val next = !_uiState.value.autoplayEnabled
        _uiState.update { it.copy(autoplayEnabled = next) }
        preferencesManager?.let { prefs ->
            viewModelScope.launch { prefs.setAutoplayEnabled(next) }
        }
    }

    fun toggleCaptions() {
        val next = !_uiState.value.captionsEnabled
        _uiState.update { it.copy(captionsEnabled = next) }
        playerEngine.setCaptionsEnabled(next)
    }

    fun selectQuality(quality: String) {
        _uiState.update { it.copy(selectedQuality = quality) }
        playerEngine.setMaxVideoHeight(qualityToMaxHeight(quality))
        preferencesManager?.let { prefs ->
            viewModelScope.launch { prefs.setDefaultPlaybackQuality(quality) }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _uiState.update { it.copy(playbackSpeed = speed, isTempFastSpeed = false) }
        playerEngine.setPlaybackSpeed(speed)
        preferencesManager?.let { prefs ->
            viewModelScope.launch { prefs.setDefaultPlaybackSpeed(speed) }
        }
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
            persistCurrentProgress(force = true)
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
        persistCurrentProgress(force = true)
        loadJob?.cancel()
        progressJob?.cancel()
        recoveryJob?.cancel()
        watchdogJob?.cancel()
        stalledDueToNetwork = false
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
        val video = _uiState.value.currentVideo ?: return
        val channel = ChannelItem(
            id = video.channelId,
            name = video.channelName,
            handle = "@${video.channelName.lowercase().replace(" ", "")}",
            avatarUrl = video.channelAvatarUrl,
            subscriberCount = video.subscriberCount
        )
        libraryStore.toggleSubscription(video.channelId, channel)
    }

    fun toggleLike() {
        val video = _uiState.value.currentVideo ?: return
        libraryStore.toggleLike(video.id, video)
    }

    fun toggleDislike() {
        val video = _uiState.value.currentVideo ?: return
        libraryStore.toggleDislike(video.id, video)
    }

    fun toggleWatchLater(video: VideoItem): Boolean = libraryStore.toggleWatchLater(video)

    fun hideVideo(videoId: String) {
        libraryStore.hideVideo(videoId)
        _uiState.update { state ->
            state.copy(relatedVideos = state.relatedVideos.filterNot { it.id == videoId })
        }
    }

    fun postComment(text: String) {
        viewModelScope.launch {
            val prefs = runCatching { preferencesManager?.preferencesFlow?.first() }.getOrNull()
            val author = prefs?.accountName?.takeIf { prefs.isLoggedIn && it.isNotBlank() } ?: "You"
            val avatar = prefs?.accountAvatarUrl.orEmpty()
            val newComment = CommentItem(
                id = "local_${System.currentTimeMillis()}",
                authorName = author,
                authorAvatarUrl = avatar,
                text = text,
                timeAgo = "Just now",
                likeCount = 0,
                replyCount = 0
            )
            _uiState.update { it.copy(comments = listOf(newComment) + it.comments) }
        }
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
                persistCurrentProgress(force = false)
            }
        }
    }

    private fun persistCurrentProgress(force: Boolean) {
        val current = _uiState.value
        val video = current.currentVideo ?: return
        if (video.isLive) return
        val positionMs = current.currentPositionMs
        val durationMs = if (current.durationMs > 0L) current.durationMs else video.durationMs
        if (positionMs <= 0L && !force) return
        if (!force && lastSavedProgressMs >= 0L &&
            kotlin.math.abs(positionMs - lastSavedProgressMs) < 2_000L
        ) {
            return
        }
        lastSavedProgressMs = positionMs
        libraryStore.updateWatchProgress(video, positionMs, durationMs)
    }

    private fun qualityToMaxHeight(quality: String): Int? = when (quality) {
        "1080p" -> 1080
        "720p" -> 720
        "480p" -> 480
        else -> null
    }

    override fun onCleared() {
        persistCurrentProgress(force = true)
        loadJob?.cancel()
        progressJob?.cancel()
        recoveryJob?.cancel()
        watchdogJob?.cancel()
        playerEngine.release()
        super.onCleared()
    }

    companion object {
        const val MAX_STREAM_RECOVERY_ATTEMPTS = 4
        const val IFRAME_WATCHDOG_TIMEOUT_MS = 8_000L
        const val MID_PLAYBACK_STALL_TIMEOUT_MS = 6_000L
        const val RECOVERY_RESET_ADVANCE_MS = 10_000L
    }
}
