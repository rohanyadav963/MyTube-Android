package com.mytube.copy.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurface
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.watch.WatchScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

val MiniPlayerHeight: Dp = 64.dp

@Composable
fun PlayerOverlay(
    viewModel: PlayerViewModel,
    bottomNavHeight: Dp,
    onShowMessage: (String) -> Unit,
    onEnterPipRequested: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val video = uiState.currentVideo ?: return

    if (uiState.playerState == PlayerState.HIDDEN) return

    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var speedSheetOnly by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<SeekFeedbackState?>(null) }
    var hudFeedback by remember { mutableStateOf(HudFeedbackState(isVolume = true, level = 0.5f, visible = false)) }

    // Continuous morph fraction: 0f = Expanded, 1f = Minimized mini-player dock
    val collapseAnim = remember {
        Animatable(if (uiState.playerState == PlayerState.MINIMIZED) 1f else 0f)
    }
    val dismissOffsetX = remember { Animatable(0f) }

    val currentPlayerState by rememberUpdatedState(uiState.playerState)
    val currentFullscreen by rememberUpdatedState(uiState.isFullscreen)

    // Sync target animations whenever PlayerState changes programmatically
    LaunchedEffect(uiState.playerState) {
        dismissOffsetX.snapTo(0f)
        when (uiState.playerState) {
            PlayerState.EXPANDED -> {
                controlsVisible = true
                collapseAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                )
            }
            PlayerState.MINIMIZED -> {
                controlsVisible = false
                collapseAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium)
                )
            }
            PlayerState.PIP -> {
                controlsVisible = false
            }
            PlayerState.HIDDEN -> Unit
        }
    }

    // Handle fullscreen orientation + immersive system bars cleanly
    LaunchedEffect(uiState.isFullscreen, uiState.playerState) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (uiState.isFullscreen && uiState.playerState == PlayerState.EXPANDED) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Auto-hide controls after 3s while playing
    LaunchedEffect(controlsVisible, uiState.isPlaying, isScrubbing, uiState.playerState, showSettingsSheet) {
        if (controlsVisible && uiState.isPlaying && !isScrubbing && !showSettingsSheet &&
            uiState.playerState == PlayerState.EXPANDED
        ) {
            delay(3_000)
            controlsVisible = false
        }
    }

    // Clear double-tap ripple after brief hold
    LaunchedEffect(seekFeedback?.triggerId) {
        if (seekFeedback != null) {
            delay(650)
            seekFeedback = null
        }
    }

    // Back press exits fullscreen -> minimizes -> falls back to app navigation
    BackHandler(enabled = uiState.playerState == PlayerState.EXPANDED) {
        if (uiState.isFullscreen) {
            viewModel.setFullscreen(false)
        } else {
            viewModel.minimize()
        }
    }

    if (showSettingsSheet) {
        PlayerSettingsSheet(
            selectedQuality = uiState.selectedQuality,
            availableQualities = uiState.availableQualities,
            playbackSpeed = uiState.playbackSpeed,
            captionsEnabled = uiState.captionsEnabled,
            captionsAvailable = uiState.streamData?.captionsAvailable ?: true,
            initialSpeedOnly = speedSheetOnly,
            onSelectQuality = viewModel::selectQuality,
            onSelectSpeed = viewModel::setPlaybackSpeed,
            onToggleCaptions = viewModel::toggleCaptions,
            onDismiss = { showSettingsSheet = false }
        )
    }

    // PiP mode renders ONLY clean full-bleed VideoSurface with zero chrome
    if (uiState.playerState == PlayerState.PIP) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            VideoSurface(
                player = viewModel.media3Player,
                videoId = video.id,
                useIFrameFallback = uiState.useIFrameFallback,
                startPositionMs = uiState.currentPositionMs,
                isPlayingRequested = uiState.isPlaying,
                onIFrameStateChanged = viewModel::onIFrameStateChanged,
                onIFrameProgressChanged = viewModel::onIFrameProgressChanged,
                onIFrameDurationChanged = viewModel::onIFrameDurationChanged,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        val isFullscreen = uiState.isFullscreen && uiState.playerState == PlayerState.EXPANDED
        val collapse = if (isFullscreen) 0f else collapseAnim.value.coerceIn(0f, 1f)

        val expandedVideoHeight = if (isFullscreen) {
            screenHeight
        } else {
            minOf(screenWidth * 9f / 16f, screenHeight * 0.42f)
        }
        val topInset = if (isFullscreen) 0.dp else statusBarTop
        val miniVideoWidth = 114.dp
        val miniTop = (screenHeight - bottomNavHeight - MiniPlayerHeight).coerceAtLeast(topInset)

        val currentTop = lerp(topInset, miniTop, collapse)
        val currentVideoWidth = lerp(screenWidth, miniVideoWidth, collapse)
        val currentVideoHeight = lerp(expandedVideoHeight, MiniPlayerHeight, collapse)
        val watchAlpha = (1f - collapse * 1.45f).coerceIn(0f, 1f)
        val miniAlpha = ((collapse - 0.55f) / 0.45f).coerceIn(0f, 1f)

        val screenWidthPx = with(density) { screenWidth.toPx() }
        val dragRangePx = with(density) { (miniTop - topInset).toPx().coerceAtLeast(1f) }
        var isLongPressActive by remember { mutableStateOf(false) }
        var brightnessLevel by remember { mutableFloatStateOf(0.5f) }

        // Backdrop scrim for expanded player & WatchScreen so tabs below never bleed through
        if (watchAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = watchAlpha }
                    .background(YtBackground)
            )
        }

        // Watch Page below the 16:9 expanded video
        if (!isFullscreen && watchAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = currentTop + currentVideoHeight)
                    .graphicsLayer { alpha = watchAlpha }
            ) {
                WatchScreen(
                    video = video,
                    relatedVideos = uiState.relatedVideos,
                    comments = uiState.comments,
                    isSubscribed = video.channelId in libraryState.subscribedChannelIds,
                    isLiked = video.id in libraryState.likedVideoIds,
                    isDisliked = video.id in libraryState.dislikedVideoIds,
                    isSavedToWatchLater = libraryState.watchLaterVideos.any { it.id == video.id },
                    watchLaterIds = libraryState.watchLaterVideos.map { it.id }.toSet(),
                    playbackSpeed = uiState.playbackSpeed,
                    onSubscribeToggle = {
                        viewModel.toggleSubscription()
                        val nowSub = video.channelId !in libraryState.subscribedChannelIds
                        onShowMessage(if (nowSub) "Subscribed to ${video.channelName}" else "Unsubscribed")
                    },
                    onLikeToggle = viewModel::toggleLike,
                    onDislikeToggle = viewModel::toggleDislike,
                    onSaveToggle = {
                        val added = viewModel.toggleWatchLater(video)
                        onShowMessage(if (added) "Saved to Watch Later" else "Removed from Watch Later")
                    },
                    onSpeedClick = {
                        speedSheetOnly = true
                        showSettingsSheet = true
                    },
                    onPostComment = viewModel::postComment,
                    onRelatedVideoClick = { nextVideo -> viewModel.playVideo(nextVideo) },
                    onToggleRelatedWatchLater = { related ->
                        val added = viewModel.toggleWatchLater(related)
                        onShowMessage(if (added) "Saved to Watch Later" else "Removed from Watch Later")
                    },
                    onHideVideo = { id ->
                        viewModel.hideVideo(id)
                        onShowMessage("Video hidden")
                    },
                    isLoadingMoreRelated = uiState.isLoadingMoreRelated,
                    canLoadMoreRelated = uiState.canLoadMoreRelated,
                    onLoadMoreRelated = viewModel::loadMoreRelatedVideos
                )
            }
        }

        // Mini-player container background + controls + 2dp red progress edge
        if (miniAlpha > 0.01f && !isFullscreen) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MiniPlayerHeight)
                    .offset {
                        IntOffset(
                            x = dismissOffsetX.value.roundToInt(),
                            y = with(density) { currentTop.toPx() }.roundToInt()
                        )
                    }
                    .graphicsLayer { alpha = miniAlpha }
                    .background(YtSurface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { viewModel.expand() }
                    )
                    .pointerInput(currentPlayerState) {
                        var totalDragX = 0f
                        var totalDragY = 0f
                        detectDragGestures(
                            onDragStart = {
                                totalDragX = 0f
                                totalDragY = 0f
                            },
                            onDragEnd = {
                                scope.launch {
                                    if (abs(totalDragX) > screenWidthPx * 0.28f) {
                                        val targetX = if (totalDragX > 0f) screenWidthPx else -screenWidthPx
                                        dismissOffsetX.animateTo(targetX, tween(180))
                                        viewModel.dismiss()
                                    } else if (totalDragY < -80f || collapseAnim.value < 0.72f) {
                                        dismissOffsetX.animateTo(0f, tween(120))
                                        viewModel.expand()
                                    } else {
                                        dismissOffsetX.animateTo(0f, spring())
                                        collapseAnim.animateTo(1f, spring())
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dismissOffsetX.animateTo(0f, spring())
                                    collapseAnim.animateTo(1f, spring())
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                totalDragX += dragAmount.x
                                totalDragY += dragAmount.y
                                scope.launch {
                                    if (abs(totalDragX) > abs(totalDragY)) {
                                        dismissOffsetX.snapTo(dismissOffsetX.value + dragAmount.x)
                                    } else {
                                        val next = (collapseAnim.value + dragAmount.y / dragRangePx)
                                            .coerceIn(0f, 1f)
                                        collapseAnim.snapTo(next)
                                    }
                                }
                            }
                        )
                    }
            ) {
                // Top hairline separator
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(YtDivider)
                        .align(Alignment.TopCenter)
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    // Reserved space for the single shared VideoSurface hovering on top
                    Box(modifier = Modifier.width(miniVideoWidth).fillMaxHeight())
                    MiniPlayerContent(
                        title = video.title,
                        channelName = video.channelName,
                        isPlaying = uiState.isPlaying,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onClose = viewModel::dismiss,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Signature 2dp red progress line along the bottom edge of the mini-player
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(YtDivider)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(
                                if (video.isLive) 1f else uiState.progressFraction
                            )
                            .height(2.dp)
                            .background(YtAccentRed)
                    )
                }
            }
        }

        // THE SINGLE LIVE VideoSurface + Gesture Layer (shared across Expanded, Fullscreen & Mini-Player!)
        Box(
            modifier = Modifier
                .width(currentVideoWidth)
                .height(currentVideoHeight)
                .offset {
                    IntOffset(
                        x = if (collapse > 0.5f) dismissOffsetX.value.roundToInt() else 0,
                        y = with(density) { currentTop.toPx() }.roundToInt()
                    )
                }
                .background(Color.Black)
                .pointerInput(currentPlayerState, currentFullscreen) {
                    if (currentPlayerState == PlayerState.MINIMIZED) return@pointerInput
                    detectTapGestures(
                        onTap = {
                            if (currentPlayerState == PlayerState.EXPANDED) {
                                controlsVisible = !controlsVisible
                            }
                        },
                        onDoubleTap = { offset ->
                            if (currentPlayerState != PlayerState.EXPANDED || video.isLive) return@detectTapGestures
                            val isForward = offset.x >= size.width / 2f
                            viewModel.seekBy(if (isForward) 10_000L else -10_000L)
                            val prev = seekFeedback
                            val nextSeconds = if (prev != null && prev.isForward == isForward) {
                                prev.totalSeconds + 10
                            } else {
                                10
                            }
                            seekFeedback = SeekFeedbackState(
                                isForward = isForward,
                                totalSeconds = nextSeconds,
                                triggerId = System.currentTimeMillis()
                            )
                        },
                        onLongPress = {
                            if (currentPlayerState == PlayerState.EXPANDED && !video.isLive) {
                                isLongPressActive = true
                                viewModel.setTempFastForward(true)
                            }
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (isLongPressActive) {
                                isLongPressActive = false
                                viewModel.setTempFastForward(false)
                            }
                        }
                    )
                }
                .pointerInput(currentPlayerState, currentFullscreen) {
                    if (currentPlayerState != PlayerState.EXPANDED) return@pointerInput
                    var dragStartX = 0f
                    var verticalMode = false
                    var startBrightness = 0.5f
                    var startVolumeFraction = 0.5f
                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            dragStartX = startOffset.x
                            verticalMode = true
                            val window = activity?.window
                            startBrightness = window?.attributes?.screenBrightness
                                ?.takeIf { it in 0f..1f } ?: brightnessLevel
                            startVolumeFraction =
                                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                        },
                        onDragEnd = {
                            if (currentFullscreen) {
                                scope.launch {
                                    delay(500)
                                    hudFeedback = hudFeedback.copy(visible = false)
                                }
                            } else {
                                scope.launch {
                                    if (collapseAnim.value > 0.25f) {
                                        viewModel.minimize()
                                    } else {
                                        collapseAnim.animateTo(0f, spring())
                                    }
                                }
                            }
                            verticalMode = false
                        },
                        onDragCancel = {
                            hudFeedback = hudFeedback.copy(visible = false)
                            if (!currentFullscreen) {
                                scope.launch { collapseAnim.animateTo(0f, spring()) }
                            }
                            verticalMode = false
                        },
                        onDrag = { change, dragAmount ->
                            if (!verticalMode) return@detectDragGestures
                            if (currentFullscreen) {
                                change.consume()
                                val deltaFraction = -dragAmount.y / size.height.coerceAtLeast(1)
                                if (dragStartX < size.width / 2f) {
                                    // Left side: smooth window brightness
                                    startBrightness = (startBrightness + deltaFraction).coerceIn(0.05f, 1f)
                                    brightnessLevel = startBrightness
                                    activity?.window?.let { win ->
                                        val lp = win.attributes
                                        lp.screenBrightness = startBrightness
                                        win.attributes = lp
                                    }
                                    hudFeedback = HudFeedbackState(
                                        isVolume = false,
                                        level = startBrightness,
                                        visible = true
                                    )
                                } else {
                                    // Right side: smooth media volume
                                    startVolumeFraction = (startVolumeFraction + deltaFraction).coerceIn(0f, 1f)
                                    val newVol = (startVolumeFraction * maxVol).roundToInt().coerceIn(0, maxVol)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                                    hudFeedback = HudFeedbackState(
                                        isVolume = true,
                                        level = startVolumeFraction,
                                        visible = true
                                    )
                                }
                            } else if (abs(dragAmount.y) > abs(dragAmount.x)) {
                                // Portrait expanded: drag down smoothly docks into mini-player
                                change.consume()
                                controlsVisible = false
                                scope.launch {
                                    val next = (collapseAnim.value + dragAmount.y / dragRangePx)
                                        .coerceIn(0f, 1f)
                                    collapseAnim.snapTo(next)
                                }
                            }
                        }
                    )
                }
        ) {
            VideoSurface(
                player = viewModel.media3Player,
                videoId = video.id,
                useIFrameFallback = uiState.useIFrameFallback,
                startPositionMs = uiState.currentPositionMs,
                isPlayingRequested = uiState.isPlaying || uiState.isBuffering,
                onIFrameStateChanged = viewModel::onIFrameStateChanged,
                onIFrameProgressChanged = viewModel::onIFrameProgressChanged,
                onIFrameDurationChanged = viewModel::onIFrameDurationChanged,
                modifier = if (!isFullscreen && collapse < 0.05f) {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .align(Alignment.Center)
                } else {
                    Modifier.fillMaxSize()
                }
            )

            // Double-Tap Seek Ripple Overlay (ExoPlayer mode)
            if (collapse < 0.15f && !uiState.useIFrameFallback) {
                DoubleTapSeekOverlay(feedback = seekFeedback)
            }

            // Long-Press 2x Speed Pill (ExoPlayer mode)
            if (collapse < 0.15f && !uiState.useIFrameFallback) {
                FastSpeedPill(
                    visible = uiState.isTempFastSpeed,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp)
                )
            }

            // Fullscreen Brightness / Volume Vertical HUD
            if (isFullscreen && !uiState.useIFrameFallback) {
                VerticalGestureHud(
                    hud = hudFeedback,
                    modifier = Modifier
                        .align(if (hudFeedback.isVolume) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 28.dp)
                )
            }

            // Expanded Player Controls Overlay (hidden when YouTube IFrame renders its own controls)
            if (collapse < 0.1f && !uiState.useIFrameFallback) {
                PlayerControlsOverlay(
                    visible = controlsVisible && !uiState.isTempFastSpeed,
                    uiState = uiState,
                    onMinimize = {
                        if (uiState.isFullscreen) {
                            viewModel.setFullscreen(false)
                        } else {
                            viewModel.minimize()
                        }
                    },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onPrevious = viewModel::playPrevious,
                    onNext = viewModel::playNext,
                    onSeekTo = viewModel::seekTo,
                    onScrubStateChange = { scrubbing -> isScrubbing = scrubbing },
                    onToggleAutoplay = viewModel::toggleAutoplay,
                    onToggleCaptions = viewModel::toggleCaptions,
                    onOpenSettings = {
                        speedSheetOnly = false
                        showSettingsSheet = true
                    },
                    onEnterPip = onEnterPipRequested,
                    onToggleFullscreen = { viewModel.setFullscreen(!uiState.isFullscreen) }
                )
            }

            // Lightweight playback error / retrying badge with tap-to-retry
            val errMsg = uiState.errorMessage
            if (errMsg != null && collapse < 0.2f) {
                val isRetrying = errMsg.startsWith("Retrying", ignoreCase = true)
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.78f))
                        .clickable {
                            if (!isRetrying) {
                                viewModel.playVideo(video, pushToBackStack = false)
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isRetrying) {
                        androidx.compose.material3.CircularProgressIndicator(
                            color = YtAccentRed,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    Text(
                        text = if (isRetrying) errMsg else "Stream unavailable",
                        style = MaterialTheme.typography.titleSmall,
                        color = YtTextPrimary
                    )
                    if (!isRetrying) {
                        Text(
                            text = "Tap to retry playback",
                            style = MaterialTheme.typography.bodySmall,
                            color = YtTextPrimary.copy(alpha = 0.75f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
