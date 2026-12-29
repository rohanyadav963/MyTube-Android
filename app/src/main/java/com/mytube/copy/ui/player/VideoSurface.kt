package com.mytube.copy.ui.player

import android.view.LayoutInflater
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import com.mytube.copy.R

/**
 * Unified hybrid video surface:
 * - Renders Media3 [PlayerView] (`TextureView`) for fast, ad-free native ExoPlayer streams.
 * - Seamlessly switches to [YouTubeIFrameSurface] (`android-youtube-player`) when
 *   [useIFrameFallback] is true (restricted music videos or 4-second ExoPlayer stall watchdog).
 */
@Composable
fun VideoSurface(
    player: Player?,
    modifier: Modifier = Modifier,
    videoId: String? = null,
    useIFrameFallback: Boolean = false,
    startPositionMs: Long = 0L,
    isPlayingRequested: Boolean = true,
    onIFrameStateChanged: (isPlaying: Boolean, isBuffering: Boolean, ended: Boolean) -> Unit = { _, _, _ -> },
    onIFrameProgressChanged: (positionMs: Long) -> Unit = {},
    onIFrameDurationChanged: (durationMs: Long) -> Unit = {}
) {
    if (useIFrameFallback && !videoId.isNullOrBlank()) {
        YouTubeIFrameSurface(
            videoId = videoId,
            startSeconds = (startPositionMs / 1000f).coerceAtLeast(0f),
            isPlayingRequested = isPlayingRequested,
            onStateChanged = onIFrameStateChanged,
            onProgressChanged = onIFrameProgressChanged,
            onDurationChanged = onIFrameDurationChanged,
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    val playerView = remember(context) {
        (LayoutInflater.from(context).inflate(R.layout.mytube_player_view, null, false) as PlayerView)
            .apply {
                useController = false
                keepScreenOn = true
            }
    }

    DisposableEffect(playerView) {
        onDispose {
            playerView.player = null
        }
    }

    AndroidView(
        factory = {
            playerView.also { view ->
                view.useController = false
                view.player = player
            }
        },
        update = { view ->
            if (view.player !== player) {
                view.player = player
            }
        },
        modifier = modifier
    )
}
