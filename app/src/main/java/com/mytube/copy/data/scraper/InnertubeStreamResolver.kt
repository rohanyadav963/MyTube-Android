package com.mytube.copy.data.scraper

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mytube.copy.domain.model.StreamData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Multi-client YouTube Innertube `/youtubei/v1/player` resolver using PO-Token-free client
 * contexts so Media3 ExoPlayer streams full videos past the 4-5 second web SABR/403 cutoff.
 *
 * Priority order (v2.0.6 un-throttled HLS first):
 * 1. [IOS] (`20.10.4`, iPhone16,2) — native un-throttled HLS (`hlsManifestUrl` `.m3u8`, zero `n`-throttle!).
 * 2. [TVHTML5_SIMPLY_EMBEDDED_PLAYER] (`2.0`) — age/embed-restricted music track fallback.
 * 3. [ANDROID_VR] (`1.60.19`, Oculus Quest 3) — direct H.264/AVC1 MP4 + AAC MP4 + muxed 360p fallback.
 * 4. [ANDROID] (`20.10.38`, Android 14) — direct H.264/AAC MP4 fallback.
 */
@Singleton
class InnertubeStreamResolver @Inject constructor(
    private val okHttpClient: OkHttpClient
) {

    data class ClientSpec(
        val name: String,
        val clientVersion: String,
        val userAgent: String,
        val clientContextJson: JsonObject,
        val thirdPartyJson: JsonObject? = null,
        val preferHls: Boolean = false
    )

    suspend fun resolveStream(videoId: String): StreamData? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        for (client in DEFAULT_CLIENTS) {
            val resolved = runCatching { fetchWithClient(videoId, client) }.getOrNull()
            if (resolved != null) {
                return@withContext resolved
            }
        }
        null
    }

    internal fun buildPlayerPayload(videoId: String, client: ClientSpec): String {
        val context = JsonObject().apply {
            add("client", client.clientContextJson.deepCopy())
            client.thirdPartyJson?.let { add("thirdParty", it.deepCopy()) }
        }
        return JsonObject().apply {
            add("context", context)
            addProperty("videoId", videoId)
            addProperty("contentCheckOk", true)
            addProperty("racyCheckOk", true)
        }.toString()
    }

    private fun fetchWithClient(videoId: String, client: ClientSpec): StreamData? {
        val bodyJson = buildPlayerPayload(videoId, client)
        val request = Request.Builder()
            .url(PLAYER_ENDPOINT)
            .header("User-Agent", client.userAgent)
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val clientWithTimeout = okHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        clientWithTimeout.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val rawText = response.body?.string().orEmpty()
            if (rawText.isBlank()) return null
            return parsePlayerResponse(videoId, rawText, client)
        }
    }

    /**
     * Pure JVM-testable parser that strips `adPlacements`/`playerAds`/`adSlots` and selects
     * the most reliable playback source (direct H.264/AAC MP4 pair, muxed MP4, or native HLS).
     */
    fun parsePlayerResponse(
        videoId: String,
        rawJson: String,
        client: ClientSpec
    ): StreamData? {
        val root = runCatching { JsonParser.parseString(rawJson).asJsonObject }.getOrNull()
            ?: return null

        // Brave-style ad stripping directly on Innertube JSON response
        AD_KEYS.forEach { key -> root.remove(key) }

        val playabilityStatus = root.getAsJsonObject("playabilityStatus")
            ?.get("status")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (playabilityStatus.isNotEmpty() && !playabilityStatus.equals("OK", ignoreCase = true)) {
            return null
        }

        val streamingData = root.getAsJsonObject("streamingData") ?: return null
        val hlsManifestUrl = streamingData.get("hlsManifestUrl")
            ?.takeIf { it.isJsonPrimitive && it.asString.isNotBlank() }
            ?.asString

        val headers = mapOf(
            "User-Agent" to client.userAgent,
            HEADER_INNERTUBE_CLIENT to client.name
        )

        val videoDetails = root.getAsJsonObject("videoDetails")
        val captionsAvailable = root.getAsJsonObject("captions") != null

        val qualities = mutableSetOf("Auto")
        var bestMuxedUrl: String? = null
        var bestMuxedHeight = -1

        streamingData.getAsJsonArray("formats")?.forEach { el ->
            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
            val url = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
                ?: return@forEach
            val height = obj.get("height")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
            if (height >= 144) qualities.add("${height}p")
            if (height > bestMuxedHeight) {
                bestMuxedHeight = height
                bestMuxedUrl = url
            }
        }

        // For IOS client, native HLS (.m3u8) plays smoothly in Media3 HlsMediaSource with zero merge/sync glitches.
        if (client.preferHls && !hlsManifestUrl.isNullOrBlank()) {
            return StreamData(
                videoId = videoId,
                videoUrl = hlsManifestUrl,
                audioUrl = null,
                fallbackMuxedUrl = bestMuxedUrl,
                qualities = sortQualities(qualities + listOf("1080p", "720p", "480p", "360p")),
                captionsAvailable = captionsAvailable,
                requestHeaders = headers
            )
        }

        // Select best hardware-compatible H.264/AVC1 MP4 video + AAC MP4 audio pair
        var bestVideoUrl: String? = null
        var bestVideoScore = -1
        var bestAudioUrl: String? = null
        var bestAudioScore = -1

        val adaptive = streamingData.getAsJsonArray("adaptiveFormats") ?: JsonArray()
        for (el in adaptive) {
            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val url = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
                ?: continue
            val mime = obj.get("mimeType")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().lowercase()
            val itag = obj.get("itag")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
            val height = obj.get("height")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
            val bitrate = obj.get("bitrate")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0

            if (mime.startsWith("video/")) {
                if (height >= 144) qualities.add("${height}p")
                val isAvc1Mp4 = mime.contains("video/mp4") && mime.contains("avc1")
                if (!isAvc1Mp4) continue
                // Cap at 1080p for smooth mobile decoding & low memory footprint
                val cappedBonus = if (height in 360..1080) 10_000 else 1_000
                val score = cappedBonus + height + (if (itag == 137 || itag == 136) 5 else 0)
                if (score > bestVideoScore) {
                    bestVideoScore = score
                    bestVideoUrl = url
                }
            } else if (mime.startsWith("audio/")) {
                val isAacMp4 = mime.contains("audio/mp4") && mime.contains("mp4a")
                if (!isAacMp4) continue
                val score = (if (itag == 140) 20_000 else 10_000) + (bitrate / 1000)
                if (score > bestAudioScore) {
                    bestAudioScore = score
                    bestAudioUrl = url
                }
            }
        }

        val sortedQualities = sortQualities(qualities)

        return when {
            bestVideoUrl != null && bestAudioUrl != null -> StreamData(
                videoId = videoId,
                videoUrl = bestVideoUrl!!,
                audioUrl = bestAudioUrl,
                fallbackMuxedUrl = bestMuxedUrl,
                qualities = sortedQualities,
                captionsAvailable = captionsAvailable,
                requestHeaders = headers
            )
            !hlsManifestUrl.isNullOrBlank() -> StreamData(
                videoId = videoId,
                videoUrl = hlsManifestUrl,
                audioUrl = null,
                fallbackMuxedUrl = bestMuxedUrl,
                qualities = sortQualities(qualities + listOf("1080p", "720p", "480p")),
                captionsAvailable = captionsAvailable,
                requestHeaders = headers
            )
            bestMuxedUrl != null -> StreamData(
                videoId = videoId,
                videoUrl = bestMuxedUrl!!,
                audioUrl = null,
                fallbackMuxedUrl = bestMuxedUrl,
                qualities = sortedQualities,
                captionsAvailable = captionsAvailable,
                requestHeaders = headers
            )
            videoDetails != null -> null
            else -> null
        }
    }

    private fun sortQualities(items: Set<String>): List<String> {
        val ordered = items.filter { it != "Auto" }
            .sortedByDescending { it.removeSuffix("p").toIntOrNull() ?: 0 }
        return listOf("Auto") + ordered.ifEmpty { listOf("1080p", "720p", "480p") }
    }

    companion object {
        const val PLAYER_ENDPOINT = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
        const val HEADER_INNERTUBE_CLIENT = "X-MyTube-Innertube-Client"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val AD_KEYS = listOf("adPlacements", "playerAds", "adSlots", "adBreakHeartbeatParams")

        val ANDROID_VR_CLIENT = ClientSpec(
            name = "ANDROID_VR",
            clientVersion = "1.60.19",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; Quest 3 Build/SQ3A.220605.009.A1) gzip",
            clientContextJson = JsonObject().apply {
                addProperty("clientName", "ANDROID_VR")
                addProperty("clientVersion", "1.60.19")
                addProperty("deviceMake", "Oculus")
                addProperty("deviceModel", "Quest 3")
                addProperty("androidSdkVersion", 32)
                addProperty("osName", "Android")
                addProperty("osVersion", "12L")
                addProperty("hl", "en")
                addProperty("gl", "IN")
            },
            preferHls = false
        )

        val IOS_CLIENT = ClientSpec(
            name = "IOS",
            clientVersion = "20.10.4",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X)",
            clientContextJson = JsonObject().apply {
                addProperty("clientName", "IOS")
                addProperty("clientVersion", "20.10.4")
                addProperty("deviceMake", "Apple")
                addProperty("deviceModel", "iPhone16,2")
                addProperty("osName", "iPhone")
                addProperty("osVersion", "18.2.0.22C152")
                addProperty("hl", "en")
                addProperty("gl", "IN")
            },
            preferHls = true
        )

        val ANDROID_CLIENT = ClientSpec(
            name = "ANDROID",
            clientVersion = "20.10.38",
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
            clientContextJson = JsonObject().apply {
                addProperty("clientName", "ANDROID")
                addProperty("clientVersion", "20.10.38")
                addProperty("androidSdkVersion", 34)
                addProperty("osName", "Android")
                addProperty("osVersion", "14")
                addProperty("hl", "en")
                addProperty("gl", "IN")
            },
            preferHls = false
        )

        val TV_EMBEDDED_CLIENT = ClientSpec(
            name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientVersion = "2.0",
            userAgent = "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/85.0.4183.93 TV Safari/537.36",
            clientContextJson = JsonObject().apply {
                addProperty("clientName", "TVHTML5_SIMPLY_EMBEDDED_PLAYER")
                addProperty("clientVersion", "2.0")
                addProperty("hl", "en")
                addProperty("gl", "IN")
            },
            thirdPartyJson = JsonObject().apply {
                addProperty("embedUrl", "https://www.youtube.com")
            },
            preferHls = false
        )

        val DEFAULT_CLIENTS: List<ClientSpec> = listOf(
            IOS_CLIENT,
            ANDROID_VR_CLIENT,
            ANDROID_CLIENT,
            TV_EMBEDDED_CLIENT
        )
    }
}
