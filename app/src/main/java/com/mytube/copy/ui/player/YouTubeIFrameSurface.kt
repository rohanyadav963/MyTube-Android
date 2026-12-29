package com.mytube.copy.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
 * Seamless Compose wrapper around PierfrancescoSoffritti's `android-youtube-player`
 * ([YouTubePlayerView]). Used automatically whenever `NewPipeExtractor` encounters a
 * restricted video or Media3 ExoPlayer fails to start within 4 seconds.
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

    val playerView = remember(context) {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            val options = IFramePlayerOptions.Builder()
                .controls(1)
                .rel(0)
                .ivLoadPolicy(3)
                .build()
            initialize(
                object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        activePlayer = youTubePlayer
                        lastLoadedId = videoId
                        youTubePlayer.loadVideo(videoId, startSeconds.coerceAtLeast(0f))
                    }

                    override fun onStateChange(
                        youTubePlayer: YouTubePlayer,
                        state: PlayerConstants.PlayerState
                    ) {
                        when (state) {
                            PlayerConstants.PlayerState.PLAYING -> onStateChanged(true, false, false)
                            PlayerConstants.PlayerState.PAUSED -> onStateChanged(false, false, false)
                            PlayerConstants.PlayerState.BUFFERING -> onStateChanged(false, true, false)
                            PlayerConstants.PlayerState.ENDED -> onStateChanged(false, false, true)
                            else -> Unit
                        }
                    }

                    override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                        onProgressChanged((second * 1000f).toLong())
                    }

                    override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
                        if (duration > 0f) {
                            onDurationChanged((duration * 1000f).toLong())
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
            player.loadVideo(videoId, startSeconds.coerceAtLeast(0f))
        }
    }

    LaunchedEffect(isPlayingRequested, activePlayer) {
        val player = activePlayer ?: return@LaunchedEffect
        if (isPlayingRequested) player.play() else player.pause()
    }

    DisposableEffect(lifecycleOwner, playerView) {
        lifecycleOwner.lifecycle.addObserver(playerView)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(playerView)
            playerView.release()
        }
    }

    AndroidView(
        factory = { playerView },
        modifier = modifier
    )
}
