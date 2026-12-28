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
 * Single reusable Media3 PlayerView backed by TextureView so Compose can smoothly morph,
 * clip, and drag the live video frame between Expanded, Fullscreen, Mini-Player, and PiP
 * without recreating the decoder surface.
 */
@Composable
fun VideoSurface(
    player: Player?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playerView = remember(context) {
        (LayoutInflater.from(context).inflate(R.layout.mytube_player_view, null, false) as PlayerView)
            .apply {
                useController = false
                keepScreenOn = true
            }
    }

    DisposableEffect(playerView, player) {
        playerView.player = player
        onDispose {
            playerView.player = null
        }
    }

    AndroidView(
        factory = { playerView },
        update = { view ->
            if (view.player !== player) {
                view.player = player
            }
        },
        modifier = modifier
    )
}
