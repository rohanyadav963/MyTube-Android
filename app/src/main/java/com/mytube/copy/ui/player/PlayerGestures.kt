package com.mytube.copy.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtTextPrimary

data class SeekFeedbackState(
    val isForward: Boolean,
    val totalSeconds: Int,
    val triggerId: Long
)

data class HudFeedbackState(
    val isVolume: Boolean,
    val level: Float, // 0f..1f
    val visible: Boolean
)

enum class VerticalSwipeAction {
    NONE,
    ENTER_FULLSCREEN,
    EXIT_FULLSCREEN,
    MINIMIZE_TO_MINI
}

/**
 * Pure JVM-testable geometry and gesture math helpers for adaptive aspect ratio,
 * 2-finger pinch-to-zoom (`1.0x..3.0x`), swipe-up/down fullscreen, and floating card corner snap.
 */
object PlayerGeometryMath {
    const val MIN_ZOOM = 1.0f
    const val MAX_ZOOM = 3.0f
    const val ZOOM_FILL_THRESHOLD = 1.08f
    const val VERTICAL_SWIPE_THRESHOLD_PX = 95f

    /**
     * Computes portrait expanded video height respecting 16:9 / 4:3 / classic ratios
     * without cropping, clamped cleanly below 45% of screen height.
     */
    fun computeAdaptivePortraitHeight(
        screenWidth: Float,
        screenHeight: Float,
        videoAspectRatio: Float
    ): Float {
        val safeRatio = if (videoAspectRatio in 0.5f..3.0f) videoAspectRatio else (16f / 9f)
        // Clamp portrait framing between 4:3 (1.33) and 16:9 (1.78) so vertical/classic clips stay clean
        val clampedRatio = safeRatio.coerceIn(4f / 3f, 21f / 9f)
        val idealHeight = screenWidth / clampedRatio
        val maxHeight = screenHeight * 0.45f
        return idealHeight.coerceAtMost(maxHeight)
    }

    fun computePinchZoomScale(currentScale: Float, zoomFactor: Float): Float {
        return (currentScale * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    fun clampZoomPan(offset: Float, containerSize: Float, scale: Float): Float {
        if (scale <= 1.001f || containerSize <= 0f) return 0f
        val maxPan = (containerSize * (scale - 1f)) / 2f
        return offset.coerceIn(-maxPan, maxPan)
    }

    fun classifyVerticalSwipe(
        totalDeltaY: Float,
        isFullscreen: Boolean,
        thresholdPx: Float = VERTICAL_SWIPE_THRESHOLD_PX
    ): VerticalSwipeAction = when {
        !isFullscreen && totalDeltaY < -thresholdPx -> VerticalSwipeAction.ENTER_FULLSCREEN
        !isFullscreen && totalDeltaY > thresholdPx -> VerticalSwipeAction.MINIMIZE_TO_MINI
        isFullscreen && totalDeltaY > thresholdPx -> VerticalSwipeAction.EXIT_FULLSCREEN
        else -> VerticalSwipeAction.NONE
    }

    /**
     * Snaps the floating mini-player card horizontally to the nearest left or right screen edge.
     */
    fun snapMiniPlayerCornerX(
        currentX: Float,
        cardWidthPx: Float,
        screenWidthPx: Float,
        marginPx: Float
    ): Float {
        val center = currentX + (cardWidthPx / 2f)
        val maxRight = (screenWidthPx - cardWidthPx - marginPx).coerceAtLeast(marginPx)
        return if (center >= screenWidthPx / 2f) maxRight else marginPx
    }

    fun formatZoomPillLabel(scale: Float): String = when {
        scale <= ZOOM_FILL_THRESHOLD -> "100%"
        scale in ZOOM_FILL_THRESHOLD..1.55f -> "Zoomed to fill"
        else -> String.format(java.util.Locale.US, "%.1fx", scale)
    }
}

@Composable
fun DoubleTapSeekOverlay(
    feedback: SeekFeedbackState?,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = feedback != null && !feedback.isForward,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(260)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.42f)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topEnd = 180.dp, bottomEnd = 180.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.FastRewind,
                        contentDescription = null,
                        tint = YtTextPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${feedback?.totalSeconds ?: 10} seconds",
                        color = YtTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = feedback != null && feedback.isForward,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(260)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.42f)
                .fillMaxHeight()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topStart = 180.dp, bottomStart = 180.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = YtTextPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${feedback?.totalSeconds ?: 10} seconds",
                        color = YtTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun FastSpeedPill(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(140)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "2x Speed",
                color = YtTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.width(5.dp))
            Icon(
                imageVector = Icons.Rounded.FastForward,
                contentDescription = null,
                tint = YtTextPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun ZoomFeedbackPill(
    label: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !label.isNullOrBlank(),
        enter = fadeIn(tween(110)),
        exit = fadeOut(tween(240)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black.copy(alpha = 0.76f))
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.ZoomIn,
                contentDescription = null,
                tint = YtTextPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label.orEmpty(),
                color = YtTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun VerticalGestureHud(
    hud: HudFeedbackState,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = hud.visible,
        enter = fadeIn(tween(100)),
        exit = fadeOut(tween(220)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = if (hud.isVolume) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.Brightness6,
                contentDescription = null,
                tint = YtTextPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(92.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.25f)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(hud.level.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (hud.isVolume) YtAccentRed else YtTextPrimary)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${(hud.level * 100).toInt()}%",
                color = YtTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
