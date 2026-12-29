package com.mytube.copy.ui.player

import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem

data class PlayerUiState(
    val playerState: PlayerState = PlayerState.HIDDEN,
    val currentVideo: VideoItem? = null,
    val streamData: StreamData? = null,
    val relatedVideos: List<VideoItem> = emptyList(),
    val comments: List<CommentItem> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val autoplayEnabled: Boolean = true,
    val captionsEnabled: Boolean = false,
    val selectedQuality: String = "Auto",
    val availableQualities: List<String> = listOf("Auto", "1080p", "720p", "480p"),
    val playbackSpeed: Float = 1.0f,
    val isTempFastSpeed: Boolean = false,
    val isFullscreen: Boolean = false,
    val canPlayPrevious: Boolean = false,
    val isLoadingMoreRelated: Boolean = false,
    val canLoadMoreRelated: Boolean = true,
    val useIFrameFallback: Boolean = false,
    val videoAspectRatio: Float = 16f / 9f,
    val errorMessage: String? = null
) {
    val effectiveSpeed: Float get() = if (isTempFastSpeed) 2.0f else playbackSpeed

    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val bufferedFraction: Float
        get() = if (durationMs > 0L) {
            (bufferedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}
