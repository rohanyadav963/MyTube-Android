package com.mytube.copy.ui.hybrid

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.data.adblock.YouTubeScriptletProvider
import com.mytube.copy.data.local.preferences.UserPreferences
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.components.MyTubeLogo
import com.mytube.copy.ui.player.DoubleTapSeekOverlay
import com.mytube.copy.ui.player.FastSpeedPill
import com.mytube.copy.ui.player.FloatingMiniPlayerCardShell
import com.mytube.copy.ui.player.FloatingMiniPlayerPreviewWidth
import com.mytube.copy.ui.player.FloatingMiniPlayerRadius
import com.mytube.copy.ui.player.HudFeedbackState
import com.mytube.copy.ui.player.MiniPlayerContent
import com.mytube.copy.ui.player.MiniPlayerHeight
import com.mytube.copy.ui.player.PlayerControlsOverlay
import com.mytube.copy.ui.player.PlayerSettingsSheet
import com.mytube.copy.ui.player.PlayerViewModel
import com.mytube.copy.ui.player.SeekFeedbackState
import com.mytube.copy.ui.player.VerticalGestureHud
import com.mytube.copy.ui.player.VideoSurface
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val TopChromeHeight = 52.dp
private val BottomChromeHeight = 58.dp
private val SessionGreen = Color(0xFF2ECC71)
private val ShieldOrange = Color(0xFFFF6D00)

/**
 * MyTube v3.0.0 Hybrid Shell:
 * - Native Top Bar (`#0F0F0F`) with MyTube logo, auto-focused Search overlay, and Google/Brave Shields avatar.
 * - Native Bottom Bar (`Home`, `Subscriptions`, `You`) auto-synced to WebView URL.
 * - Both Native Bars smoothly hide/show with YouTube-style scroll animations (`12dp` threshold).
 * - Shielded `m.youtube.com` WebView body with redundant web headers/upsells hidden and Brave-style ad-blocking.
 * - Instant Native Media3 ExoPlayer takeover (`IOS` HLS + `TextureView`) on `/watch?v={videoId}`.
 * - Modern YouTube-style Floating Mini-Player Card on Back / swipe-down while WebView returns to Home/Search.
 */
@Composable
fun HybridMainScreen(
    playerViewModel: PlayerViewModel,
    accountPrefs: UserPreferences,
    adBlockEngine: AdBlockEngine,
    scriptletProvider: YouTubeScriptletProvider,
    preferencesManager: UserPreferencesManager,
    sessionReloadSignal: Int = 0,
    onAccountClick: () -> Unit,
    onEnterPipRequested: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val libraryState by playerViewModel.libraryState.collectAsStateWithLifecycle()

    var currentUrl by remember { mutableStateOf(HybridUrlUtils.HOME_URL) }
    var lastBrowseUrl by remember { mutableStateOf(HybridUrlUtils.HOME_URL) }
    var canWebGoBack by remember { mutableStateOf(false) }
    var webProgress by remember { mutableIntStateOf(0) }
    var barsVisible by remember { mutableStateOf(true) }
    var showSearchOverlay by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var lastHandledVideoId by remember { mutableStateOf<String?>(null) }

    var controlsVisible by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<SeekFeedbackState?>(null) }
    var hudFeedback by remember { mutableStateOf(HudFeedbackState(isVolume = true, level = 0.5f, visible = false)) }
    var isLongPressActive by remember { mutableStateOf(false) }
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }
    val dismissOffsetX = remember { Animatable(0f) }

    val thresholdPx = remember(density) { with(density) { 12.dp.roundToPx() } }
    val currentBarsVisible by rememberUpdatedState(barsVisible)
    val currentPlayerState by rememberUpdatedState(playerUiState.playerState)
    val currentFullscreen by rememberUpdatedState(playerUiState.isFullscreen)

    // Keep reference to the single reusable WebView
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun takeOverVideo(videoId: String, titleHint: String?, channelHint: String?) {
        val currentId = playerViewModel.uiState.value.currentVideo?.id
        if (currentId == videoId && playerViewModel.uiState.value.playerState != PlayerState.HIDDEN) {
            if (playerViewModel.uiState.value.playerState == PlayerState.MINIMIZED) {
                playerViewModel.expand()
            }
            return
        }
        if (lastHandledVideoId == videoId && playerViewModel.uiState.value.playerState == PlayerState.EXPANDED) {
            return
        }
        lastHandledVideoId = videoId
        val placeholder = VideoItem(
            id = videoId,
            title = titleHint?.takeIf { it.isNotBlank() } ?: "Loading video...",
            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hq720.jpg",
            duration = "",
            viewsText = "",
            uploadedAt = "",
            channelId = "ch_$videoId",
            channelName = channelHint?.takeIf { it.isNotBlank() } ?: "YouTube",
            channelAvatarUrl = "",
            subscriberCount = "",
            isLive = false,
            isShort = false,
            description = "",
            likeCount = 0L
        )
        playerViewModel.playVideo(placeholder)
    }

    val webView = remember(context) {
        ShieldedYouTubeWebViewFactory.create(
            context = context,
            adBlockEngine = adBlockEngine,
            scriptletProvider = scriptletProvider,
            preferencesManager = preferencesManager,
            callbacks = object : HybridWebViewCallbacks {
                override fun onUrlChanged(url: String) {
                    currentUrl = url
                    canWebGoBack = webViewRef?.canGoBack() == true
                    if (HybridUrlUtils.extractWatchVideoId(url) == null && HybridUrlUtils.isYouTubeUrl(url)) {
                        lastBrowseUrl = url
                    }
                }

                override fun onWatchVideoDetected(videoId: String, titleHint: String?, channelHint: String?) {
                    takeOverVideo(videoId, titleHint, channelHint)
                }

                override fun onWatchMetadata(title: String, channelName: String) {
                    playerViewModel.updateCurrentVideoMetadata(title, channelName)
                }

                override fun onScrollDelta(scrollY: Int, dy: Int) {
                    if (playerViewModel.uiState.value.playerState != PlayerState.EXPANDED) {
                        barsVisible = HybridUrlUtils.computeChromeVisibility(
                            scrollY = scrollY,
                            dy = dy,
                            thresholdPx = thresholdPx,
                            currentlyVisible = currentBarsVisible
                        )
                    }
                }

                override fun onLoadingProgress(progress: Int) {
                    webProgress = progress
                    if (progress == 100) {
                        canWebGoBack = webViewRef?.canGoBack() == true
                    }
                }
            }
        ).also { webViewRef = it }
    }

    // Reload feed immediately after Google login or sign-out so CookieManager changes apply live
    LaunchedEffect(sessionReloadSignal) {
        if (sessionReloadSignal > 0) {
            webView.reload()
        }
    }

    // Re-sync watch takeover if next video changes programmatically (e.g. autoplay / Next button)
    LaunchedEffect(playerUiState.currentVideo?.id, playerUiState.playerState) {
        val vid = playerUiState.currentVideo?.id
        if (playerUiState.playerState == PlayerState.EXPANDED && !vid.isNullOrBlank()) {
            val activeWebVid = HybridUrlUtils.extractWatchVideoId(currentUrl)
            if (activeWebVid != vid) {
                webView.loadUrl(HybridUrlUtils.buildWatchUrl(vid))
            }
            ShieldedYouTubeWebViewFactory.silenceWebPlayer(webView)
            delay(350)
            ShieldedYouTubeWebViewFactory.silenceWebPlayer(webView)
            controlsVisible = true
        }
        dismissOffsetX.snapTo(0f)
    }

    // Fullscreen orientation + immersive system bars
    LaunchedEffect(playerUiState.isFullscreen, playerUiState.playerState) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (playerUiState.isFullscreen && playerUiState.playerState == PlayerState.EXPANDED) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(webView) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            runCatching {
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    // Auto-hide controls after 3s while playing
    LaunchedEffect(controlsVisible, playerUiState.isPlaying, isScrubbing, playerUiState.playerState, showSettingsSheet) {
        if (controlsVisible && playerUiState.isPlaying && !isScrubbing && !showSettingsSheet &&
            playerUiState.playerState == PlayerState.EXPANDED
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

    fun minimizeToFloatingCardAndBrowse() {
        playerViewModel.minimize()
        barsVisible = true
        if (HybridUrlUtils.extractWatchVideoId(currentUrl) != null) {
            // Return WebView cleanly to Home/Search so user scrolls freely while watching floating preview
            if (webView.canGoBack()) {
                webView.goBack()
                webView.postDelayed({
                    if (HybridUrlUtils.extractWatchVideoId(webView.url) != null) {
                        webView.loadUrl(lastBrowseUrl)
                    }
                }, 180L)
            } else {
                webView.loadUrl(lastBrowseUrl)
            }
        }
    }

    // System Back handling
    BackHandler(enabled = showSearchOverlay) {
        showSearchOverlay = false
    }
    BackHandler(enabled = !showSearchOverlay && playerUiState.playerState == PlayerState.EXPANDED) {
        if (playerUiState.isFullscreen) {
            playerViewModel.setFullscreen(false)
        } else {
            minimizeToFloatingCardAndBrowse()
        }
    }
    BackHandler(
        enabled = !showSearchOverlay &&
            playerUiState.playerState != PlayerState.EXPANDED &&
            canWebGoBack
    ) {
        webView.goBack()
    }

    if (showSettingsSheet) {
        PlayerSettingsSheet(
            selectedQuality = playerUiState.selectedQuality,
            availableQualities = playerUiState.availableQualities,
            playbackSpeed = playerUiState.playbackSpeed,
            captionsEnabled = playerUiState.captionsEnabled,
            captionsAvailable = playerUiState.streamData?.captionsAvailable ?: true,
            initialSpeedOnly = false,
            onSelectQuality = playerViewModel::selectQuality,
            onSelectSpeed = playerViewModel::setPlaybackSpeed,
            onToggleCaptions = playerViewModel::toggleCaptions,
            onDismiss = { showSettingsSheet = false }
        )
    }

    // PiP mode renders clean full-bleed TextureView only
    if (playerUiState.playerState == PlayerState.PIP && playerUiState.currentVideo != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            VideoSurface(
                player = playerViewModel.media3Player,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isExpanded = playerUiState.playerState == PlayerState.EXPANDED && playerUiState.currentVideo != null
    val isMinimized = playerUiState.playerState == PlayerState.MINIMIZED && playerUiState.currentVideo != null
    val isFullscreen = isExpanded && playerUiState.isFullscreen

    val showTopBar = !isExpanded && !isFullscreen && barsVisible && !showSearchOverlay
    val showBottomBar = !isExpanded && !isFullscreen && barsVisible && !showSearchOverlay

    val activeTab = HybridUrlUtils.classifyTab(currentUrl)
    val animatedTopInset by animateDpAsState(
        targetValue = when {
            isFullscreen -> 0.dp
            isExpanded -> statusBarTop
            showTopBar -> statusBarTop + TopChromeHeight
            else -> statusBarTop
        },
        animationSpec = tween(durationMillis = 220),
        label = "webTopPadding"
    )
    // Smoothly drop floating mini-player card from ~72dp above Bottom Nav down to 12dp when Bottom Nav hides
    val floatingBottomMargin by animateDpAsState(
        targetValue = if (showBottomBar) BottomChromeHeight + 12.dp else 12.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "floatingMiniMargin"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(YtBackground)
    ) {
        val screenWidth = maxWidth
        val screenWidthPx = with(density) { screenWidth.toPx() }
        val expandedVideoHeight = if (isFullscreen) maxHeight else screenWidth * 9f / 16f

        // 1. Shielded YouTube Mobile Web Body
        AndroidView(
            factory = { webView },
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = if (isExpanded && !isFullscreen) statusBarTop + expandedVideoHeight else animatedTopInset
                )
        )

        // 2. Native Top Bar (Scroll-Aware Hide/Show)
        AnimatedVisibility(
            visible = showTopBar,
            enter = slideInVertically(initialOffsetY = { -it }, animationSpec = tween(220)) + fadeIn(tween(180)),
            exit = slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(220)) + fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(YtBackground)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TopChromeHeight)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MyTubeLogo()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showSearchOverlay = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Search",
                                tint = YtTextPrimary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(34.dp)
                                .clickable(onClick = onAccountClick),
                            contentAlignment = Alignment.Center
                        ) {
                            if (accountPrefs.isLoggedIn && !accountPrefs.accountAvatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = accountPrefs.accountAvatarUrl,
                                    contentDescription = accountPrefs.accountName ?: "Account",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(YtSurfaceElevated)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(YtAccentRed),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (accountPrefs.accountName?.firstOrNull() ?: 'M').uppercase(),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = YtTextPrimary
                                    )
                                }
                            }
                            // Live session green dot or Brave Shields orange indicator dot
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(YtBackground)
                                    .padding(1.5.dp)
                                    .clip(CircleShape)
                                    .background(if (accountPrefs.isLoggedIn) SessionGreen else ShieldOrange)
                            )
                        }
                    }
                }
                if (webProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { webProgress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = YtAccentRed,
                        trackColor = YtSurfaceElevated
                    )
                } else {
                    HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
                }
            }
        }

        // 3. Expanded / Fullscreen Native Media3 ExoPlayer (TextureView) docked at top
        if (isExpanded) {
            val video = playerUiState.currentVideo!!
            val audioManager = remember(context) {
                context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isFullscreen) 0.dp else statusBarTop)
                    .height(expandedVideoHeight)
                    .background(Color.Black)
                    .align(Alignment.TopCenter)
                    .pointerInput(currentPlayerState, currentFullscreen) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                if (video.isLive) return@detectTapGestures
                                val isForward = offset.x >= size.width / 2f
                                playerViewModel.seekBy(if (isForward) 10_000L else -10_000L)
                                val prev = seekFeedback
                                val nextSec = if (prev != null && prev.isForward == isForward) prev.totalSeconds + 10 else 10
                                seekFeedback = SeekFeedbackState(isForward, nextSec, System.currentTimeMillis())
                            },
                            onLongPress = {
                                if (!video.isLive) {
                                    isLongPressActive = true
                                    playerViewModel.setTempFastForward(true)
                                }
                            },
                            onPress = {
                                tryAwaitRelease()
                                if (isLongPressActive) {
                                    isLongPressActive = false
                                    playerViewModel.setTempFastForward(false)
                                }
                            }
                        )
                    }
                    .pointerInput(currentFullscreen) {
                        var dragStartX = 0f
                        var dragY = 0f
                        var startBrightness = 0.5f
                        var startVol = 0.5f
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        detectDragGestures(
                            onDragStart = { start ->
                                dragStartX = start.x
                                dragY = 0f
                                startBrightness = activity?.window?.attributes?.screenBrightness
                                    ?.takeIf { it in 0f..1f } ?: brightnessLevel
                                startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                            },
                            onDragEnd = {
                                if (currentFullscreen) {
                                    scope.launch {
                                        delay(450)
                                        hudFeedback = hudFeedback.copy(visible = false)
                                    }
                                } else if (dragY > 140f) {
                                    minimizeToFloatingCardAndBrowse()
                                }
                            },
                            onDragCancel = {
                                hudFeedback = hudFeedback.copy(visible = false)
                            },
                            onDrag = { change, dragAmount ->
                                dragY += dragAmount.y
                                if (currentFullscreen) {
                                    change.consume()
                                    val delta = -dragAmount.y / size.height.coerceAtLeast(1)
                                    if (dragStartX < size.width / 2f) {
                                        startBrightness = (startBrightness + delta).coerceIn(0.05f, 1f)
                                        brightnessLevel = startBrightness
                                        activity?.window?.let { win ->
                                            val lp = win.attributes
                                            lp.screenBrightness = startBrightness
                                            win.attributes = lp
                                        }
                                        hudFeedback = HudFeedbackState(false, startBrightness, true)
                                    } else {
                                        startVol = (startVol + delta).coerceIn(0f, 1f)
                                        audioManager.setStreamVolume(
                                            AudioManager.STREAM_MUSIC,
                                            (startVol * maxVol).roundToInt().coerceIn(0, maxVol),
                                            0
                                        )
                                        hudFeedback = HudFeedbackState(true, startVol, true)
                                    }
                                }
                            }
                        )
                    }
            ) {
                VideoSurface(
                    player = playerViewModel.media3Player,
                    modifier = if (!isFullscreen) {
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f).align(Alignment.Center)
                    } else {
                        Modifier.fillMaxSize()
                    }
                )
                DoubleTapSeekOverlay(feedback = seekFeedback)
                FastSpeedPill(
                    visible = playerUiState.isTempFastSpeed,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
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
                    visible = controlsVisible && !playerUiState.isTempFastSpeed,
                    uiState = playerUiState,
                    onMinimize = {
                        if (isFullscreen) playerViewModel.setFullscreen(false)
                        else minimizeToFloatingCardAndBrowse()
                    },
                    onTogglePlayPause = playerViewModel::togglePlayPause,
                    onPrevious = playerViewModel::playPrevious,
                    onNext = {
                        playerViewModel.playNext()
                        playerViewModel.uiState.value.currentVideo?.id?.let { nextId ->
                            lastHandledVideoId = nextId
                            webView.loadUrl(HybridUrlUtils.buildWatchUrl(nextId))
                        }
                    },
                    onSeekTo = playerViewModel::seekTo,
                    onScrubStateChange = { isScrubbing = it },
                    onToggleAutoplay = playerViewModel::toggleAutoplay,
                    onToggleCaptions = playerViewModel::toggleCaptions,
                    onOpenSettings = { showSettingsSheet = true },
                    onEnterPip = onEnterPipRequested,
                    onToggleFullscreen = { playerViewModel.setFullscreen(!isFullscreen) }
                )

                val errMsg = playerUiState.errorMessage
                if (errMsg != null) {
                    val isRetrying = errMsg.startsWith("Retrying", ignoreCase = true)
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.78f))
                            .clickable {
                                if (!isRetrying) playerViewModel.playVideo(video, pushToBackStack = false)
                            }
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isRetrying) {
                            CircularProgressIndicator(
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

        // 4. Modern YouTube-Style Floating Mini-Player Card (animates down when Bottom Bar hides!)
        if (isMinimized) {
            val video = playerUiState.currentVideo!!
            FloatingMiniPlayerCardShell(
                progressFraction = playerUiState.progressFraction,
                isLive = video.isLive,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = floatingBottomMargin)
                    .height(MiniPlayerHeight)
                    .offset { IntOffset(x = dismissOffsetX.value.roundToInt(), y = 0) }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { playerViewModel.expand() }
                    )
                    .pointerInput(Unit) {
                        var totalX = 0f
                        var totalY = 0f
                        detectDragGestures(
                            onDragStart = { totalX = 0f; totalY = 0f },
                            onDragEnd = {
                                scope.launch {
                                    when {
                                        abs(totalX) > screenWidthPx * 0.28f -> {
                                            dismissOffsetX.animateTo(
                                                if (totalX > 0f) screenWidthPx else -screenWidthPx,
                                                tween(180)
                                            )
                                            lastHandledVideoId = null
                                            playerViewModel.dismiss()
                                        }
                                        totalY < -65f -> {
                                            dismissOffsetX.snapTo(0f)
                                            playerViewModel.expand()
                                        }
                                        else -> dismissOffsetX.animateTo(0f, spring())
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch { dismissOffsetX.animateTo(0f, spring()) }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                totalX += dragAmount.x
                                totalY += dragAmount.y
                                if (abs(totalX) > abs(totalY)) {
                                    scope.launch { dismissOffsetX.snapTo(dismissOffsetX.value + dragAmount.x) }
                                }
                            }
                        )
                    }
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .width(FloatingMiniPlayerPreviewWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(topStart = FloatingMiniPlayerRadius, bottomStart = FloatingMiniPlayerRadius))
                            .background(Color.Black)
                    ) {
                        VideoSurface(
                            player = playerViewModel.media3Player,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    MiniPlayerContent(
                        title = video.title,
                        channelName = video.channelName,
                        isPlaying = playerUiState.isPlaying,
                        onTogglePlayPause = playerViewModel::togglePlayPause,
                        onClose = {
                            lastHandledVideoId = null
                            playerViewModel.dismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5. Native Bottom Navigation Bar (Scroll-Aware Hide/Show)
        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(220)) + fadeIn(tween(180)),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(220)) + fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            HybridBottomBar(
                activeTab = activeTab,
                onSelectTab = { tab ->
                    barsVisible = true
                    if (tab == HybridTab.HOME && activeTab == HybridTab.HOME &&
                        HybridUrlUtils.extractWatchVideoId(currentUrl) == null
                    ) {
                        webView.evaluateJavascript("window.scrollTo({top: 0, behavior: 'smooth'});", null)
                    } else {
                        if (isExpanded) playerViewModel.minimize()
                        lastBrowseUrl = tab.url
                        webView.loadUrl(tab.url)
                    }
                }
            )
        }

        // 6. Auto-Focused Native Search Overlay
        if (showSearchOverlay) {
            HybridSearchOverlay(
                query = searchQuery,
                recentSearches = libraryState.recentSearches,
                onQueryChange = { searchQuery = it },
                onSubmit = { submitted ->
                    val clean = submitted.trim()
                    if (clean.isNotEmpty()) {
                        playerViewModel.libraryStore.addSearchQuery(clean)
                        val searchUrl = HybridUrlUtils.buildSearchUrl(clean)
                        lastBrowseUrl = searchUrl
                        if (isExpanded) playerViewModel.minimize()
                        barsVisible = true
                        webView.loadUrl(searchUrl)
                        showSearchOverlay = false
                    }
                },
                onClose = { showSearchOverlay = false }
            )
        }
    }
}

@Composable
private fun HybridBottomBar(
    activeTab: HybridTab,
    onSelectTab: (HybridTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(YtBackground)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = YtDivider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BottomChromeHeight),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HybridTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val tint = if (selected) YtTextPrimary else YtTextSecondary
                val icon = when (tab) {
                    HybridTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
                    HybridTab.SUBSCRIPTIONS -> if (selected) Icons.Filled.Subscriptions else Icons.Outlined.Subscriptions
                    HybridTab.LIBRARY -> if (selected) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibrary
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HybridSearchOverlay(
    query: String,
    recentSearches: List<String>,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YtBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                keyboard?.hide()
                onClose()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = YtTextPrimary
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(YtSurfaceElevated)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search YouTube",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YtTextSecondary
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = YtTextPrimary),
                    cursorBrush = SolidColor(YtTextPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboard?.hide()
                            onSubmit(query)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear",
                        tint = YtTextPrimary
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(12.dp))
            }
        }
        HorizontalDivider(color = YtDivider, thickness = 0.5.dp)

        if (recentSearches.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Recent searches",
                style = MaterialTheme.typography.labelMedium,
                color = YtTextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                recentSearches.take(10).forEach { chip ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(YtSurfaceElevated)
                            .border(0.5.dp, YtDivider, RoundedCornerShape(16.dp))
                            .clickable {
                                keyboard?.hide()
                                onQueryChange(chip)
                                onSubmit(chip)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = YtTextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelMedium,
                            color = YtTextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
