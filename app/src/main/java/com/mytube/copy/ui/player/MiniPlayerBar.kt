package com.mytube.copy.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtTextPrimary

val FloatingMiniPlayerWidth: Dp = 165.dp
val FloatingMiniPlayerHeight: Dp = 94.dp
val FloatingMiniPlayerCornerRadius: Dp = 14.dp

/**
 * Compact, text-free, draggable floating video mini-player card (`165.dp × 94.dp`, `14.dp` corners)
 * with translucent circular Play/Pause (left) and Close `✕` (right) buttons plus a subtle 2dp
 * red bottom progress line.
 */
@Composable
fun FloatingMiniPlayerCard(
    isPlaying: Boolean,
    progressFraction: Float,
    isLive: Boolean,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    videoContent: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(FloatingMiniPlayerCornerRadius)
    Box(
        modifier = modifier
            .shadow(elevation = 12.dp, shape = shape, clip = false)
            .clip(shape)
            .background(Color.Black)
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.14f), shape = shape)
    ) {
        // Live video stream filling the card cleanly
        Box(modifier = Modifier.fillMaxSize()) {
            videoContent()
        }

        // Translucent circular controls: Play/Pause (left) and Close X (right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0x88000000))
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = YtTextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0x88000000))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close player",
                    tint = YtTextPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        // Thin 2dp YouTube-red progress line along the very bottom edge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.18f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (isLive) 1f else progressFraction.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(YtAccentRed)
            )
        }
    }
}
