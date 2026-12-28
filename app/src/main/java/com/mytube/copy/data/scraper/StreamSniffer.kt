package com.mytube.copy.data.scraper

import com.mytube.copy.domain.model.StreamData
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

enum class StreamKind {
    MUXED,
    VIDEO_ONLY,
    AUDIO_ONLY,
    UNKNOWN
}

/**
 * Pure JVM-testable helper that classifies outgoing `googlevideo.com` playback URLs,
 * strips byte-range query parameters (`range`, `rn`, `rbuf`) so Media3 ExoPlayer controls
 * buffering natively, and strictly prefers hardware-accelerated H.264/AVC1 MP4 + AAC MP4
 * streams over AV1/VP9 WebM to prevent black-screen / audio-only playback on Android.
 */
object StreamSniffer {

    private val MUXED_ITAGS = setOf("18", "22", "37", "38")
    private val STRIPPED_PARAMS = setOf("range", "rn", "rbuf")

    // Codec preference bonus: H.264/AVC1 MP4 (+10_000) & AAC MP4 audio (+10_000)
    // always outrank VP9/AV1/WebM so hardware MediaCodec never renders a black screen.
    private const val MP4_CODEC_BONUS = 10_000

    private val QUALITY_SCORES = mapOf(
        // H.264 / AVC1 MP4 video-only (hardware-decoded on virtually every Android device)
        "137" to (MP4_CODEC_BONUS + 1080),
        "299" to (MP4_CODEC_BONUS + 1085), // 1080p60
        "136" to (MP4_CODEC_BONUS + 720),
        "298" to (MP4_CODEC_BONUS + 725),  // 720p60
        "135" to (MP4_CODEC_BONUS + 480),
        "134" to (MP4_CODEC_BONUS + 360),
        "133" to (MP4_CODEC_BONUS + 240),
        // VP9 / AV1 fallbacks (used only if no AVC1/MP4 stream is observed)
        "248" to 1080, "303" to 1085, "399" to 1070,
        "247" to 720, "302" to 725, "398" to 710,
        "244" to 480, "397" to 470,
        "243" to 360, "396" to 350,
        "271" to 1440, "308" to 1445, "400" to 1430,
        "313" to 2160, "315" to 2165, "401" to 2150,
        // Muxed MP4 fallbacks
        "22" to (MP4_CODEC_BONUS + 720),
        "18" to (MP4_CODEC_BONUS + 360),
        // Audio-only streams (AAC MP4 preferred over Opus/WebM for universal sync)
        "140" to (MP4_CODEC_BONUS + 128),
        "141" to (MP4_CODEC_BONUS + 256),
        "139" to (MP4_CODEC_BONUS + 48),
        "251" to 160,
        "250" to 70,
        "249" to 50
    )

    fun isGooglevideoPlaybackUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        val path = uri.rawPath.orEmpty().lowercase(Locale.US)
        return (host == "googlevideo.com" || host.endsWith(".googlevideo.com")) &&
            path.contains("/videoplayback")
    }

    /**
     * Strips `range`, `rn`, and `rbuf` query parameters while preserving all signature,
     * expiration, and routing parameters untouched so ExoPlayer controls byte-range requests.
     */
    fun stripRangeParams(url: String): String {
        val questionIdx = url.indexOf('?')
        if (questionIdx < 0) return url
        val fragmentIdx = url.indexOf('#', startIndex = questionIdx)
        val base = url.substring(0, questionIdx)
        val query = if (fragmentIdx >= 0) {
            url.substring(questionIdx + 1, fragmentIdx)
        } else {
            url.substring(questionIdx + 1)
        }
        val fragment = if (fragmentIdx >= 0) url.substring(fragmentIdx) else ""

        val kept = query.split('&').filter { param ->
            if (param.isEmpty()) return@filter false
            val key = param.substringBefore('=').lowercase(Locale.US)
            key !in STRIPPED_PARAMS
        }
        return if (kept.isEmpty()) {
            "$base$fragment"
        } else {
            "$base?${kept.joinToString("&")}$fragment"
        }
    }

    fun extractQueryParam(url: String, name: String): String? {
        val query = url.substringAfter('?', missingDelimiterValue = "")
            .substringBefore('#')
        if (query.isEmpty()) return null
        val target = name.lowercase(Locale.US)
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            val key = (if (eq >= 0) pair.substring(0, eq) else pair).lowercase(Locale.US)
            if (key == target) {
                val rawValue = if (eq >= 0) pair.substring(eq + 1) else ""
                return runCatching { URLDecoder.decode(rawValue, "UTF-8") }.getOrDefault(rawValue)
            }
        }
        return null
    }

    fun detectStreamKind(url: String): StreamKind {
        val itag = extractQueryParam(url, "itag")
        if (itag != null && itag in MUXED_ITAGS) {
            return StreamKind.MUXED
        }
        val mime = extractQueryParam(url, "mime")?.lowercase(Locale.US).orEmpty()
        return when {
            mime.startsWith("video/") -> StreamKind.VIDEO_ONLY
            mime.startsWith("audio/") -> StreamKind.AUDIO_ONLY
            else -> StreamKind.UNKNOWN
        }
    }

    fun estimateQualityScore(url: String): Int {
        val itag = extractQueryParam(url, "itag")
        val base = QUALITY_SCORES[itag] ?: 0
        if (base > 0) return base
        // Fallback: prefer video/mp4 or audio/mp4 even for unknown itags
        val mime = extractQueryParam(url, "mime")?.lowercase(Locale.US).orEmpty()
        return when {
            mime.contains("mp4") -> MP4_CODEC_BONUS
            else -> 1
        }
    }

    fun isMp4Preferred(url: String): Boolean = estimateQualityScore(url) >= MP4_CODEC_BONUS
}

/**
 * Thread-safe accumulator collecting candidate streams observed for a single video watch request.
 */
class SniffedStreamAccumulator(
    private val videoId: String
) {
    @Volatile
    private var bestVideoUrl: String? = null
    @Volatile
    private var bestVideoScore: Int = -1
    @Volatile
    private var bestAudioUrl: String? = null
    @Volatile
    private var bestAudioScore: Int = -1
    @Volatile
    private var bestMuxedUrl: String? = null
    @Volatile
    private var bestMuxedScore: Int = -1
    @Volatile
    private var capturedHeaders: Map<String, String> = emptyMap()

    @Synchronized
    fun onCandidateUrl(rawUrl: String, headers: Map<String, String>) {
        if (!StreamSniffer.isGooglevideoPlaybackUrl(rawUrl)) return
        val cleanUrl = StreamSniffer.stripRangeParams(rawUrl)
        val kind = StreamSniffer.detectStreamKind(cleanUrl)
        val score = StreamSniffer.estimateQualityScore(cleanUrl)

        if (headers.isNotEmpty()) {
            capturedHeaders = capturedHeaders + headers
        }

        when (kind) {
            StreamKind.VIDEO_ONLY -> {
                if (bestVideoUrl == null || score > bestVideoScore) {
                    bestVideoUrl = cleanUrl
                    bestVideoScore = score
                }
            }
            StreamKind.AUDIO_ONLY -> {
                if (bestAudioUrl == null || score > bestAudioScore) {
                    bestAudioUrl = cleanUrl
                    bestAudioScore = score
                }
            }
            StreamKind.MUXED -> {
                if (bestMuxedUrl == null || score > bestMuxedScore) {
                    bestMuxedUrl = cleanUrl
                    bestMuxedScore = score
                }
            }
            StreamKind.UNKNOWN -> Unit
        }
    }

    @Synchronized
    fun hasCompleteHdPair(): Boolean = bestVideoUrl != null && bestAudioUrl != null

    @Synchronized
    fun hasMp4HdPair(): Boolean =
        bestVideoUrl != null && bestAudioUrl != null &&
            StreamSniffer.isMp4Preferred(bestVideoUrl!!) &&
            StreamSniffer.isMp4Preferred(bestAudioUrl!!)

    @Synchronized
    fun hasPlayableFallback(): Boolean = hasCompleteHdPair() || bestMuxedUrl != null

    @Synchronized
    fun buildStreamData(): StreamData? {
        val video = bestVideoUrl
        val audio = bestAudioUrl
        val muxed = bestMuxedUrl
        val isMp4Pair = video != null && audio != null &&
            StreamSniffer.isMp4Preferred(video) &&
            StreamSniffer.isMp4Preferred(audio)

        return when {
            // Prefer compatible H.264/AVC1 MP4 video + AAC MP4 audio pair when available,
            // retaining muxed stream as instant progressive fallback on decoder error.
            isMp4Pair -> StreamData(
                videoId = videoId,
                videoUrl = video!!,
                audioUrl = audio,
                fallbackMuxedUrl = muxed,
                qualities = listOf("Auto", "1080p", "720p", "480p"),
                captionsAvailable = true,
                requestHeaders = capturedHeaders
            )
            // When adaptive streams are AV1/VP9/Opus and a clean muxed MP4 (itag 18/22) exists,
            // use the muxed ProgressiveMediaSource to avoid hardware decoder crashes / black screens.
            muxed != null -> StreamData(
                videoId = videoId,
                videoUrl = muxed,
                audioUrl = null,
                fallbackMuxedUrl = muxed,
                qualities = listOf("Auto", "720p", "480p"),
                captionsAvailable = true,
                requestHeaders = capturedHeaders
            )
            video != null && audio != null -> StreamData(
                videoId = videoId,
                videoUrl = video,
                audioUrl = audio,
                fallbackMuxedUrl = null,
                qualities = listOf("Auto", "1080p", "720p", "480p"),
                captionsAvailable = true,
                requestHeaders = capturedHeaders
            )
            video != null -> StreamData(
                videoId = videoId,
                videoUrl = video,
                audioUrl = null,
                fallbackMuxedUrl = null,
                qualities = listOf("Auto", "1080p", "720p", "480p"),
                captionsAvailable = true,
                requestHeaders = capturedHeaders
            )
            else -> null
        }
    }
}
