package com.mytube.copy.ui.player

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.account.SessionCookieUtils

/**
 * Media3 ExoPlayer + MediaSession wrapper built strictly on ApplicationContext.
 *
 * Uses streaming-only memory buffers via [DefaultLoadControl] (no unbounded temp files),
 * attaches `User-Agent`, `Referer`, and `Cookie` headers (with `CookieManager` fallback),
 * uses [ProgressiveMediaSource] for muxed MP4 streams and [MergingMediaSource] for
 * compatible H.264/AAC pairs, and reports playback errors cleanly for auto-recovery.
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
                    40_000,
                    1_500,
                    3_000
                )
                .setTargetBufferBytes(24 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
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
            val is403 = isHttp403Error(error)
            Log.e(TAG, "ExoPlayer error (code=${error.errorCodeName}, is403=$is403): ${error.message}", error)
            eventCallback?.invoke(
                snapshot().copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = if (is403) {
                        "Retrying stream..."
                    } else {
                        "Retrying stream..."
                    },
                    isHttp403 = is403,
                    isPlaybackError = true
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
        try {
            val dataSourceFactory = buildHttpDataSourceFactory(streamData.requestHeaders)
            val progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
            val adaptiveFactory = DefaultMediaSourceFactory(dataSourceFactory)

            val metadata = MediaMetadata.Builder()
                .setTitle(video.title)
                .setArtist(video.channelName)
                .setArtworkUri(Uri.parse(video.thumbnailUrl))
                .build()

            val videoItem = MediaItem.Builder()
                .setMediaId(video.id)
                .setUri(Uri.parse(streamData.videoUrl))
                .setMediaMetadata(metadata)
                .build()

            val audioUrl = streamData.audioUrl
            if (!audioUrl.isNullOrBlank()) {
                val videoSource = adaptiveFactory.createMediaSource(videoItem)
                val audioSource = adaptiveFactory.createMediaSource(
                    MediaItem.fromUri(Uri.parse(audioUrl))
                )
                exoPlayer.setMediaSource(MergingMediaSource(videoSource, audioSource))
            } else {
                val isHlsOrDash = streamData.videoUrl.contains(".m3u8", ignoreCase = true) ||
                    streamData.videoUrl.contains(".mpd", ignoreCase = true)
                val source = if (isHlsOrDash) {
                    adaptiveFactory.createMediaSource(videoItem)
                } else {
                    progressiveFactory.createMediaSource(videoItem)
                }
                exoPlayer.setMediaSource(source)
            }

            exoPlayer.prepare()
            exoPlayer.playWhenReady = autoPlay
            emitSnapshot()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load stream for videoId=${video.id}", t)
            eventCallback?.invoke(
                snapshot().copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = "Retrying stream...",
                    isPlaybackError = true
                )
            )
        }
    }

    private fun buildHttpDataSourceFactory(
        headers: Map<String, String>
    ): DefaultHttpDataSource.Factory {
        val mergedHeaders = LinkedHashMap<String, String>(headers)
        if (mergedHeaders["User-Agent"].isNullOrBlank()) {
            mergedHeaders["User-Agent"] = SessionCookieUtils.MOBILE_CHROME_USER_AGENT
        }
        if (mergedHeaders["Referer"].isNullOrBlank()) {
            mergedHeaders["Referer"] = "https://www.youtube.com/"
        }
        if (mergedHeaders["Cookie"].isNullOrBlank()) {
            val cookie = runCatching {
                val cm = CookieManager.getInstance()
                cm.getCookie("https://m.youtube.com")
                    ?: cm.getCookie("https://youtube.com")
                    ?: cm.getCookie("https://www.youtube.com")
            }.getOrNull()
            if (!cookie.isNullOrBlank()) {
                mergedHeaders["Cookie"] = cookie
            }
        }

        return DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent(mergedHeaders["User-Agent"])
            .setDefaultRequestProperties(mergedHeaders)
    }

    private fun isHttp403Error(error: PlaybackException): Boolean {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 403) {
                return true
            }
            cause = cause.cause
        }
        return error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
            error.message?.contains("403") == true
    }

    companion object {
        private const val TAG = "Media3PlayerEngine"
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
