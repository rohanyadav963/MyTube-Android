package com.mytube.copy.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.watch.WatchScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

val MiniPlayerHeight: Dp = FloatingMiniPlayerHeight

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
    var isLongPressActive by remember { mutableStateOf(false) }
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }

    // Pinch-to-Zoom state (1.0f..3.0f)
    var zoomScale by remember { mutableFloatStateOf(1.0f) }
    var zoomOffsetX by remember { mutableFloatStateOf(0f) }
    var zoomOffsetY by remember { mutableFloatStateOf(0f) }
    var zoomPillLabel by remember { mutableStateOf<String?>(null) }
    var zoomPillTrigger by remember { mutableStateOf(0L) }

    val currentFullscreen by rememberUpdatedState(uiState.isFullscreen)

    // Reset zoom on video switch or minimize
    LaunchedEffect(video.id, uiState.playerState) {
        if (uiState.playerState != PlayerState.EXPANDED) {
            zoomScale = 1.0f
            zoomOffsetX = 0f
            zoomOffsetY = 0f
            zoomPillLabel = null
        } else {
            controlsVisible = true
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
            controller.show(WindowInsetsCompat.Type.systemBars())
            if (uiState.playerState == PlayerState.EXPANDED) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                delay(450)
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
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

    LaunchedEffect(seekFeedback?.triggerId) {
        if (seekFeedback != null) {
            delay(650)
            seekFeedback = null
        }
    }

    LaunchedEffect(zoomPillTrigger) {
        if (zoomPillTrigger > 0L) {
            delay(1_100)
            zoomPillLabel = null
        }
    }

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

    // PiP mode renders ONLY clean full-bleed VideoSurface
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

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenWidthDp = maxWidth
        val screenHeightDp = maxHeight
        val screenWidthPx = with(density) { screenWidthDp.toPx() }
        val screenHeightPx = with(density) { screenHeightDp.toPx() }
        val isFullscreen = uiState.isFullscreen && uiState.playerState == PlayerState.EXPANDED
        val topInset = if (isFullscreen) 0.dp else statusBarTop

        // Adaptive portrait height respecting 16:9 / 4:3 / classic ratios with 200dp minimum
        val portraitVideoHeightDp = with(density) {
            PlayerGeometryMath.computeAdaptivePortraitHeight(
                screenWidth = screenWidthPx,
                screenHeight = screenHeightPx,
                videoAspectRatio = uiState.videoAspectRatio
            ).toDp()
        }.coerceAtLeast(200.dp)
        val expandedVideoHeightDp = if (isFullscreen) screenHeightDp else portraitVideoHeightDp

        if (uiState.playerState == PlayerState.EXPANDED) {
            // Backdrop scrim for expanded watch mode
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(YtBackground)
            )

            // Watch Page directly underneath the adaptive video surface
            if (!isFullscreen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topInset + expandedVideoHeightDp)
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

            // Expanded / Fullscreen Video Container with Pinch-to-Zoom, Swipe Up/Down, Double-Tap & 2x Speed
            val videoHeightPx = with(density) { expandedVideoHeightDp.toPx() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topInset)
                    .height(expandedVideoHeightDp)
                    .background(Color.Black)
                    .align(Alignment.TopCenter)
                    .pointerInput(currentFullscreen) {
                        if (uiState.useIFrameFallback) return@pointerInput
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                if (video.isLive) return@detectTapGestures
                                val isForward = offset.x >= size.width / 2f
                                viewModel.seekBy(if (isForward) 10_000L else -10_000L)
                                val prev = seekFeedback
                                val nextSeconds = if (prev != null && prev.isForward == isForward) {
                                    prev.totalSeconds + 10
                                } else {
                                    10
                                }
                                seekFeedback = SeekFeedbackState(isForward, nextSeconds, System.currentTimeMillis())
                            },
                            onLongPress = {
                                if (!video.isLive) {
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
                    // Multi-touch 2-finger pinch-to-zoom (1.0x..3.0x) + single-finger swipe up/down & HUD
                    .pointerInput(currentFullscreen, uiState.useIFrameFallback) {
                        if (uiState.useIFrameFallback) return@pointerInput
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startX = down.position.x
                            var totalDragX = 0f
                            var totalDragY = 0f
                            var usedPinch = false
                            var startBrightness = activity?.window?.attributes?.screenBrightness
                                ?.takeIf { it in 0f..1f } ?: brightnessLevel
                            var startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol

                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    usedPinch = true
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (zoom != 1f || pan.x != 0f || pan.y != 0f) {
                                        val nextScale = PlayerGeometryMath.computePinchZoomScale(zoomScale, zoom)
                                        zoomScale = nextScale
                                        zoomOffsetX = PlayerGeometryMath.clampZoomPan(
                                            zoomOffsetX + pan.x, screenWidthPx, nextScale
                                        )
                                        zoomOffsetY = PlayerGeometryMath.clampZoomPan(
                                            zoomOffsetY + pan.y, videoHeightPx, nextScale
                                        )
                                        zoomPillLabel = PlayerGeometryMath.formatZoomPillLabel(nextScale)
                                        zoomPillTrigger = System.currentTimeMillis()
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (!usedPinch && pressedCount == 1) {
                                    val change = event.changes.first()
                                    val delta = change.position - change.previousPosition
                                    totalDragX += delta.x
                                    totalDragY += delta.y

                                    // If zoomed in, single-finger pans inside the zoomed video frame
                                    if (zoomScale > 1.05f) {
                                        zoomOffsetX = PlayerGeometryMath.clampZoomPan(
                                            zoomOffsetX + delta.x, screenWidthPx, zoomScale
                                        )
                                        zoomOffsetY = PlayerGeometryMath.clampZoomPan(
                                            zoomOffsetY + delta.y, videoHeightPx, zoomScale
                                        )
                                        change.consume()
                                    } else if (currentFullscreen && abs(totalDragY) > abs(totalDragX) && abs(totalDragY) > 12f) {
                                        // Fullscreen edge vertical drags adjust brightness (left) / volume (right)
                                        val isLeftEdge = startX < size.width * 0.28f
                                        val isRightEdge = startX > size.width * 0.72f
                                        if (isLeftEdge || isRightEdge) {
                                            val deltaFrac = -delta.y / size.height.coerceAtLeast(1)
                                            if (isLeftEdge) {
                                                startBrightness = (startBrightness + deltaFrac).coerceIn(0.05f, 1f)
                                                brightnessLevel = startBrightness
                                                activity?.window?.let { win ->
                                                    val lp = win.attributes
                                                    lp.screenBrightness = startBrightness
                                                    win.attributes = lp
                                                }
                                                hudFeedback = HudFeedbackState(false, startBrightness, true)
                                            } else {
                                                startVolume = (startVolume + deltaFrac).coerceIn(0f, 1f)
                                                audioManager.setStreamVolume(
                                                    AudioManager.STREAM_MUSIC,
                                                    (startVolume * maxVol).roundToInt().coerceIn(0, maxVol),
                                                    0
                                                )
                                                hudFeedback = HudFeedbackState(true, startVolume, true)
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            if (hudFeedback.visible) {
                                scope.launch {
                                    delay(450)
                                    hudFeedback = hudFeedback.copy(visible = false)
                                }
                            }

                            if (!usedPinch && zoomScale <= 1.05f && abs(totalDragY) > abs(totalDragX) * 1.25f) {
                                val inCenterBand = !currentFullscreen || (startX in (size.width * 0.25f)..(size.width * 0.75f))
                                if (inCenterBand) {
                                    when (PlayerGeometryMath.classifyVerticalSwipe(totalDragY, currentFullscreen)) {
                                        VerticalSwipeAction.ENTER_FULLSCREEN -> viewModel.setFullscreen(true)
                                        VerticalSwipeAction.EXIT_FULLSCREEN -> viewModel.setFullscreen(false)
                                        VerticalSwipeAction.MINIMIZE_TO_MINI -> viewModel.minimize()
                                        VerticalSwipeAction.NONE -> Unit
                                    }
                                }
                            }
                        }
                    }
            ) {
                VideoSurface(
                    player = viewModel.media3Player,
                    videoId = video.id,
                    useIFrameFallback = uiState.useIFrameFallback,
                    startPositionMs = uiState.currentPositionMs,
                    isPlayingRequested = uiState.isPlaying || uiState.isBuffering,
                    zoomToFill = isFullscreen && zoomScale > PlayerGeometryMath.ZOOM_FILL_THRESHOLD,
                    onIFrameStateChanged = viewModel::onIFrameStateChanged,
                    onIFrameProgressChanged = viewModel::onIFrameProgressChanged,
                    onIFrameDurationChanged = viewModel::onIFrameDurationChanged,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = zoomOffsetX
                            translationY = zoomOffsetY
                        }
                )

                if (!uiState.useIFrameFallback) {
                    DoubleTapSeekOverlay(feedback = seekFeedback)
                    FastSpeedPill(
                        visible = uiState.isTempFastSpeed,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp)
                    )
                    ZoomFeedbackPill(
                        label = zoomPillLabel,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp)
                    )
                    if (isFullscreen) {
                        VerticalGestureHud(
                            hud = hudFeedback,
                            modifier = Modifier
                                .align(if (hudFeedback.isVolume) Alignment.CenterStart else Alignment.CenterEnd)
                                .padding(horizontal = 28.dp)
                        )
                    }
                    PlayerControlsOverlay(
                        visible = controlsVisible && !uiState.isTempFastSpeed,
                        uiState = uiState,
                        onMinimize = {
                            if (isFullscreen) viewModel.setFullscreen(false)
                            else viewModel.minimize()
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
                        onToggleFullscreen = { viewModel.setFullscreen(!isFullscreen) }
                    )
                } else if (!isFullscreen) {
                    // Compact minimize button over IFrame player so users can always collapse to mini-card
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .width(34.dp)
                            .height(34.dp)
                            .background(Color(0x66000000), shape = androidx.compose.foundation.shape.CircleShape)
                            .clickable { viewModel.minimize() },
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = androidx.compose.material.icons.Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Minimize player",
                            tint = YtTextPrimary
                        )
                    }
                }

                // Error fallback tap target (only shown if explicitly set)
                val errMsg = uiState.errorMessage
                if (errMsg != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.78f))
                            .clickable { viewModel.playVideo(video, pushToBackStack = false) }
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (errMsg.startsWith("Retrying", ignoreCase = true)) {
                            CircularProgressIndicator(
                                color = YtAccentRed,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.titleSmall,
                            color = YtTextPrimary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else if (uiState.playerState == PlayerState.MINIMIZED) {
            // Compact Draggable Floating Mini-Player Card (165.dp x 94.dp, 14.dp corners)
            val cardWidthPx = with(density) { FloatingMiniPlayerWidth.toPx() }
            val cardHeightPx = with(density) { FloatingMiniPlayerHeight.toPx() }
            val marginPx = with(density) { 12.dp.toPx() }
            val bottomNavPx = with(density) { bottomNavHeight.toPx() }
            val minY = with(density) { (statusBarTop + 12.dp).toPx() }
            val maxY = (screenHeightPx - bottomNavPx - cardHeightPx - marginPx).coerceAtLeast(minY)
            val defaultX = (screenWidthPx - cardWidthPx - marginPx).coerceAtLeast(marginPx)

            val miniX = remember(screenWidthPx) { Animatable(defaultX) }
            val miniY = remember(maxY) { Animatable(maxY) }

            FloatingMiniPlayerCard(
                isPlaying = uiState.isPlaying,
                progressFraction = uiState.progressFraction,
                isLive = video.isLive,
                onTogglePlayPause = viewModel::togglePlayPause,
                onClose = viewModel::dismiss,
                modifier = Modifier
                    .width(FloatingMiniPlayerWidth)
                    .height(FloatingMiniPlayerHeight)
                    .offset { IntOffset(miniX.value.roundToInt(), miniY.value.roundToInt()) }
                    .clickable { viewModel.expand() }
                    .pointerInput(screenWidthPx, maxY) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                scope.launch {
                                    miniX.snapTo(
                                        (miniX.value + dragAmount.x)
                                            .coerceIn(marginPx, (screenWidthPx - cardWidthPx - marginPx).coerceAtLeast(marginPx))
                                    )
                                    miniY.snapTo((miniY.value + dragAmount.y).coerceIn(minY, maxY))
                                }
                            },
                            onDragEnd = {
                                val snapX = PlayerGeometryMath.snapMiniPlayerCornerX(
                                    currentX = miniX.value,
                                    cardWidthPx = cardWidthPx,
                                    screenWidthPx = screenWidthPx,
                                    marginPx = marginPx
                                )
                                scope.launch {
                                    miniX.animateTo(
                                        targetValue = snapX,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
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
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
