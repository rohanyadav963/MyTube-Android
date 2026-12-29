package com.mytube.copy.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * Bulletproof Compose wrapper around PierfrancescoSoffritti's `android-youtube-player`
 * ([YouTubePlayerView]). Always initializes with `enableAutomaticInitialization = false`,
 * attaches/detaches lifecycle cleanly, reads the latest `videoId`/`startSeconds` via
 * [rememberUpdatedState], and never pauses the stream during initial mount.
 */
@Composable
fun YouTubeIFrameSurface(
    videoId: String,
    startSeconds: Float = 0f,
    isPlayingRequested: Boolean = true,
    onStateChanged: (isPlaying: Boolean, isBuffering: Boolean, ended: Boolean) -> Unit = { _, _, _ -> },
    onProgressChanged: (positionMs: Long) -> Unit = {},
    onDurationChanged: (durationMs: Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var activePlayer by remember { mutableStateOf<YouTubePlayer?>(null) }
    var lastLoadedId by remember { mutableStateOf<String?>(null) }
    var hasEverPlayed by remember { mutableStateOf(false) }

    val currentVideoId by rememberUpdatedState(videoId)
    val currentStartSeconds by rememberUpdatedState(startSeconds)
    val currentOnStateChanged by rememberUpdatedState(onStateChanged)
    val currentOnProgressChanged by rememberUpdatedState(onProgressChanged)
    val currentOnDurationChanged by rememberUpdatedState(onDurationChanged)

    val playerView = remember(context) {
        YouTubePlayerView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            enableAutomaticInitialization = false
            val options = IFramePlayerOptions.Builder()
                .controls(1)
                .rel(0)
                .ivLoadPolicy(3)
                .origin("https://www.youtube.com")
                .build()
            initialize(
                object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        activePlayer = youTubePlayer
                        val targetId = currentVideoId
                        val resumeSec = currentStartSeconds.coerceAtLeast(0f)
                        lastLoadedId = targetId
                        youTubePlayer.loadVideo(targetId, resumeSec)
                    }

                    override fun onStateChange(
                        youTubePlayer: YouTubePlayer,
                        state: PlayerConstants.PlayerState
                    ) {
                        when (state) {
                            PlayerConstants.PlayerState.PLAYING -> {
                                hasEverPlayed = true
                                currentOnStateChanged(true, false, false)
                            }
                            PlayerConstants.PlayerState.PAUSED -> currentOnStateChanged(false, false, false)
                            PlayerConstants.PlayerState.BUFFERING -> currentOnStateChanged(false, true, false)
                            PlayerConstants.PlayerState.ENDED -> currentOnStateChanged(false, false, true)
                            else -> Unit
                        }
                    }

                    override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                        currentOnProgressChanged((second * 1000f).toLong())
                    }

                    override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
                        if (duration > 0f) {
                            currentOnDurationChanged((duration * 1000f).toLong())
                        }
                    }
                },
                options
            )
        }
    }

    LaunchedEffect(videoId, activePlayer) {
        val player = activePlayer ?: return@LaunchedEffect
        if (lastLoadedId != videoId) {
            lastLoadedId = videoId
            hasEverPlayed = false
            player.loadVideo(videoId, currentStartSeconds.coerceAtLeast(0f))
        }
    }

    LaunchedEffect(isPlayingRequested, activePlayer) {
        val player = activePlayer ?: return@LaunchedEffect
        if (isPlayingRequested) {
            player.play()
        } else if (hasEverPlayed) {
            player.pause()
        }
    }

    DisposableEffect(lifecycleOwner, playerView) {
        lifecycleOwner.lifecycle.addObserver(playerView)
        onDispose {
            runCatching { activePlayer?.pause() }
            activePlayer = null
            lifecycleOwner.lifecycle.removeObserver(playerView)
            playerView.release()
        }
    }

    AndroidView(
        factory = { playerView },
        modifier = modifier
    )
}
