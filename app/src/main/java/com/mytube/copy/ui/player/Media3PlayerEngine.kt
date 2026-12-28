package com.mytube.copy.ui.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem

/**
 * Media3 ExoPlayer + MediaSession wrapper built strictly on ApplicationContext
 * so Activity configuration changes never leak video decoders or windows.
 */
@OptIn(UnstableApi::class)
class Media3PlayerEngine(
    context: Context
) : PlayerEngine {

    private val appContext = context.applicationContext
    private var eventCallback: ((PlaybackEventSnapshot) -> Unit)? = null

    private val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    15_000,
                    50_000,
                    1_500,
                    3_000
                )
                .build()
        )
        .build()

    private val mediaSession: MediaSession = MediaSession.Builder(appContext, exoPlayer)
        .setId("mytube_copy_media_session")
        .build()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            emitSnapshot()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            emitSnapshot(ended = playbackState == Player.STATE_ENDED)
        }

        override fun onPlayerError(error: PlaybackException) {
            eventCallback?.invoke(
                snapshot().copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = error.localizedMessage ?: "Playback error"
                )
            )
        }
    }

    init {
        exoPlayer.addListener(playerListener)
    }

    override val media3Player: Player
        get() = exoPlayer

    override fun setListener(onEvent: (PlaybackEventSnapshot) -> Unit) {
        eventCallback = onEvent
    }

    override fun load(video: VideoItem, streamData: StreamData, autoPlay: Boolean) {
        val mediaItem = MediaItem.Builder()
            .setMediaId(video.id)
            .setUri(Uri.parse(streamData.videoUrl))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .setArtist(video.channelName)
                    .setArtworkUri(Uri.parse(video.thumbnailUrl))
                    .build()
            )
            .build()

        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = autoPlay
        emitSnapshot()
    }

    override fun play() {
        exoPlayer.playWhenReady = true
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
        }
        exoPlayer.play()
    }

    override fun pause() {
        exoPlayer.pause()
    }

    override fun seekTo(positionMs: Long) {
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        exoPlayer.seekTo(positionMs.coerceIn(0L, duration))
        emitSnapshot()
    }

    override fun seekBy(deltaMs: Long) {
        seekTo(exoPlayer.currentPosition + deltaMs)
    }

    override fun setPlaybackSpeed(speed: Float) {
        exoPlayer.playbackParameters = PlaybackParameters(speed.coerceIn(0.25f, 3.0f))
    }

    override fun setMaxVideoHeight(maxHeightPx: Int?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (maxHeightPx == null) {
            builder.clearVideoSizeConstraints()
        } else {
            builder.setMaxVideoSize(Int.MAX_VALUE, maxHeightPx)
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    override fun setCaptionsEnabled(enabled: Boolean) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
        if (enabled) {
            builder.setPreferredTextLanguage("en")
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    override fun stopAndClear() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        emitSnapshot()
    }

    override fun snapshot(): PlaybackEventSnapshot {
        val duration = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        return PlaybackEventSnapshot(
            isPlaying = exoPlayer.isPlaying,
            isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
            durationMs = duration,
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
            bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L),
            ended = exoPlayer.playbackState == Player.STATE_ENDED,
            errorMessage = null
        )
    }

    private fun emitSnapshot(ended: Boolean = false) {
        val base = snapshot()
        eventCallback?.invoke(if (ended) base.copy(ended = true) else base)
    }

    override fun release() {
        exoPlayer.removeListener(playerListener)
        mediaSession.release()
        exoPlayer.release()
    }
}
