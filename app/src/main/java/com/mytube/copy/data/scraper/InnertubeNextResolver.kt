package com.mytube.copy.data.scraper

import com.google.gson.JsonObject
import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class InnertubeNextResult(
    val relatedVideos: List<VideoItem> = emptyList(),
    val comments: List<CommentItem> = emptyList(),
    val channelAvatarUrl: String = "",
    val subscriberCount: String = "",
    val continuationToken: String? = null
)

/**
 * Direct Innertube `/youtubei/v1/next` resolver fetching 15+ real "Up next" related videos
 * (supporting both 2026 `lockupViewModel` and legacy `compactVideoRenderer`/`videoWithContextRenderer`),
 * watch owner avatar/subscriber count, inline comments, and `continuationToken` for infinite scroll.
 */
@Singleton
class InnertubeNextResolver @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val adBlockEngine: AdBlockEngine
) {

    suspend fun fetchNext(videoId: String): InnertubeNextResult? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null

        val blockDecision = adBlockEngine.shouldBlockRequest(NEXT_ENDPOINT, "https://www.youtube.com/", "xhr")
        if (blockDecision.shouldBlock) return@withContext null

        val payload = JsonObject().apply {
            add("context", buildWebContext())
            addProperty("videoId", videoId)
        }.toString()

        executeNext(videoId, payload)
    }

    suspend fun fetchMoreRelated(videoId: String, continuationToken: String): InnertubeNextResult? =
        withContext(Dispatchers.IO) {
            if (continuationToken.isBlank()) return@withContext null
            val blockDecision = adBlockEngine.shouldBlockRequest(NEXT_ENDPOINT, "https://www.youtube.com/", "xhr")
            if (blockDecision.shouldBlock) return@withContext null

            val payload = JsonObject().apply {
                add("context", buildWebContext())
                addProperty("continuation", continuationToken)
            }.toString()

            executeNext(videoId, payload)
        }

    private fun executeNext(videoId: String, payload: String): InnertubeNextResult? {
        val request = Request.Builder()
            .url(NEXT_ENDPOINT)
            .header("User-Agent", WEB_USER_AGENT)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val clientWithTimeout = okHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        return runCatching {
            clientWithTimeout.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                parseNextResponse(videoId, raw)
            }
        }.getOrNull()
    }

    fun parseNextResponse(videoId: String, rawJson: String): InnertubeNextResult {
        val related = YouTubeJsonParser.parseVideosFromInitialData(rawJson, FeedCategory.ALL)
            .filter { it.id != videoId }
        val comments = YouTubeJsonParser.parseCommentsFromInitialData(rawJson)
        val owner = YouTubeJsonParser.parseWatchOwnerFromInitialData(rawJson)
        val continuation = YouTubeJsonParser.extractRelatedContinuationToken(rawJson)
        return InnertubeNextResult(
            relatedVideos = related,
            comments = comments,
            channelAvatarUrl = owner.avatarUrl,
            subscriberCount = owner.subscriberCount,
            continuationToken = continuation
        )
    }

    private fun buildWebContext(): JsonObject = JsonObject().apply {
        add(
            "client",
            JsonObject().apply {
                addProperty("clientName", "WEB")
                addProperty("clientVersion", WEB_CLIENT_VERSION)
                addProperty("hl", "en")
                addProperty("gl", "IN")
            }
        )
    }

    companion object {
        const val NEXT_ENDPOINT = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
        private const val WEB_CLIENT_VERSION = "2.20250101.00.00"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
