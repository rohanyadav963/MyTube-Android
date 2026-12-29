package com.mytube.copy.ui.player

import androidx.media3.common.Player
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem

data class PlaybackEventSnapshot(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val currentPositionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val ended: Boolean = false,
    val errorMessage: String? = null,
    val isHttp403: Boolean = false,
    val isPlaybackError: Boolean = false,
    val isNetworkError: Boolean = false,
    val videoAspectRatio: Float = 0f
)

interface PlayerEngine {
    val media3Player: Player?
    fun setListener(onEvent: (PlaybackEventSnapshot) -> Unit)
    fun load(video: VideoItem, streamData: StreamData, autoPlay: Boolean = true)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun setPlaybackSpeed(speed: Float)
    fun setMaxVideoHeight(maxHeightPx: Int?)
    fun setCaptionsEnabled(enabled: Boolean)
    fun stopAndClear()
    fun snapshot(): PlaybackEventSnapshot
    fun release()
}
