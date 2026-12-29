package com.mytube.copy.ui.player

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtLiveBadge
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary
import com.mytube.copy.ui.util.FormatUtils

private val TranslucentDarkBg = Color(0x66000000)

@Composable
fun PlayerControlsOverlay(
    visible: Boolean,
    uiState: PlayerUiState,
    onMinimize: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onScrubStateChange: (Boolean) -> Unit,
    onToggleAutoplay: () -> Unit,
    onToggleCaptions: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val video = uiState.currentVideo ?: return
    val context = LocalContext.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val displayedFraction = if (isScrubbing) scrubFraction else uiState.progressFraction
    val displayedPositionMs = if (isScrubbing) {
        (scrubFraction * uiState.durationMs).toLong()
    } else {
        uiState.currentPositionMs
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.60f),
                        0.45f to Color.Black.copy(alpha = 0.22f),
                        1f to Color.Black.copy(alpha = 0.68f)
                    )
                )
        ) {
            // TOP ROW: Down-chevron (left) | Autoplay pill, Cast, CC, Settings Gear (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onMinimize,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "Minimize player",
                        tint = YtTextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                if (uiState.isFullscreen) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = video.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = YtTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = video.channelName,
                            style = MaterialTheme.typography.bodySmall,
                            color = YtTextSecondary,
                            maxLines = 1
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                // Autoplay Toggle Switch Pill
                AutoplaySwitchPill(
                    enabled = uiState.autoplayEnabled,
                    onClick = onToggleAutoplay
                )

                Spacer(modifier = Modifier.width(4.dp))

                // Cast Button (opens Android Cast / Wireless Display picker)
                IconButton(
                    onClick = { launchSystemCastPicker(context) },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Cast,
                        contentDescription = "Cast",
                        tint = YtTextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Captions (CC) Toggle
                IconButton(
                    onClick = onToggleCaptions,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.captionsEnabled) {
                            Icons.Rounded.ClosedCaption
                        } else {
                            Icons.Outlined.ClosedCaption
                        },
                        contentDescription = "Captions",
                        tint = if (uiState.captionsEnabled) YtTextPrimary else YtTextPrimary.copy(alpha = 0.80f),
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Settings Gear
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Player settings",
                        tint = YtTextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // CENTER ROW: Three translucent circular dark buttons (#66000000)
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(TranslucentDarkBg)
                        .clickable(onClick = onPrevious),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous video",
                        tint = YtTextPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(TranslucentDarkBg)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.isBuffering) {
                        CircularProgressIndicator(
                            color = YtTextPrimary,
                            strokeWidth = 2.8.dp,
                            modifier = Modifier.size(32.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                            tint = YtTextPrimary,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(TranslucentDarkBg)
                        .clickable(enabled = uiState.relatedVideos.isNotEmpty(), onClick = onNext),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next video",
                        tint = if (uiState.relatedVideos.isNotEmpty()) YtTextPrimary else YtTextSecondary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // BOTTOM ROW: Timestamp pill (left) | Fullscreen circle (right) + spaced red seekbar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Dark translucent timestamp pill
                    if (video.isLive) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(TranslucentDarkBg)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(YtLiveBadge)
                            )
                            Text(
                                text = "LIVE",
                                color = YtTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(TranslucentDarkBg)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = FormatUtils.formatDuration(displayedPositionMs),
                                color = YtTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = " / ${FormatUtils.formatDuration(uiState.durationMs)}",
                                color = YtTextPrimary.copy(alpha = 0.78f),
                                fontSize = 12.sp
                            )
                        }
                    }

                    // Bottom-right circular translucent Fullscreen button
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(TranslucentDarkBg)
                            .clickable(onClick = onToggleFullscreen),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (uiState.isFullscreen) {
                                Icons.Outlined.FullscreenExit
                            } else {
                                Icons.Outlined.Fullscreen
                            },
                            contentDescription = "Toggle fullscreen",
                            tint = YtTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Full-width YouTube Red (#FF0033) scrubbable seekbar with circular red thumb dot
                if (!video.isLive) {
                    YouTubeBottomSeekbar(
                        progress = displayedFraction,
                        buffered = uiState.bufferedFraction,
                        onScrub = { fraction ->
                            isScrubbing = true
                            scrubFraction = fraction
                            onScrubStateChange(true)
                        },
                        onScrubEnd = {
                            val targetMs = (scrubFraction * uiState.durationMs).toLong()
                            onSeekTo(targetMs)
                            isScrubbing = false
                            onScrubStateChange(false)
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(YtLiveBadge)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun AutoplaySwitchPill(
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(38.dp)
            .height(20.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = if (enabled) 0.42f else 0.24f))
            .clickable(onClick = onClick),
        contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .size(16.dp)
                .clip(CircleShape)
                .background(if (enabled) YtTextPrimary else Color.White.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (enabled) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                contentDescription = if (enabled) "Autoplay on" else "Autoplay off",
                tint = Color.Black,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

@Composable
private fun YouTubeBottomSeekbar(
    progress: Float,
    buffered: Float,
    onScrub: (Float) -> Unit,
    onScrubEnd: () -> Unit
) {
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var activeDragX by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .onSizeChanged { size -> trackWidthPx = size.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                    onScrub(frac)
                    onScrubEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        activeDragX = start.x
                        onScrub((activeDragX / trackWidthPx).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        activeDragX = (activeDragX + dragAmount).coerceIn(0f, trackWidthPx)
                        onScrub(activeDragX / trackWidthPx)
                    },
                    onDragEnd = { onScrubEnd() },
                    onDragCancel = { onScrubEnd() }
                )
            },
        contentAlignment = Alignment.BottomStart
    ) {
        // Inactive track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(Color.White.copy(alpha = 0.28f))
        )
        // Buffered track
        Box(
            modifier = Modifier
                .fillMaxWidth(buffered.coerceIn(0f, 1f))
                .height(3.dp)
                .background(Color.White.copy(alpha = 0.52f))
        )
        // Played red track
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(3.dp)
                .background(YtAccentRed)
        )
        // Visible circular red thumb dot anchored at progress tip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(bottom = 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val clamped = progress.coerceIn(0f, 1f)
            if (clamped > 0.005f) {
                Spacer(modifier = Modifier.weight(clamped))
            }
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(YtAccentRed)
            )
            if (clamped < 0.995f) {
                Spacer(modifier = Modifier.weight(1f - clamped))
            }
        }
    }
}

private fun launchSystemCastPicker(context: Context) {
    val castIntent = Intent(Settings.ACTION_CAST_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(castIntent) }
        .onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
}
