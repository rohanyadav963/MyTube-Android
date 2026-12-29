package com.mytube.copy.data.scraper

import com.google.gson.JsonObject
import com.mytube.copy.data.adblock.AdBlockEngine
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

data class InnertubePagedVideos(
    val videos: List<VideoItem> = emptyList(),
    val continuationToken: String? = null
)

/**
 * Direct Innertube `/youtubei/v1/search` and `/youtubei/v1/browse` client supporting
 * true unlimited `continuation` token pagination for Home Feed and Search Results.
 */
@Singleton
class InnertubeFeedClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val adBlockEngine: AdBlockEngine
) {

    suspend fun search(query: String): InnertubePagedVideos? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext null
        val payload = JsonObject().apply {
            add("context", buildWebContext())
            addProperty("query", clean)
        }.toString()
        executePaged(SEARCH_ENDPOINT, payload, FeedCategory.ALL)
    }

    suspend fun searchContinuation(token: String): InnertubePagedVideos? = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext null
        val payload = JsonObject().apply {
            add("context", buildWebContext())
            addProperty("continuation", token)
        }.toString()
        executePaged(SEARCH_ENDPOINT, payload, FeedCategory.ALL)
    }

    suspend fun browseHome(category: String): InnertubePagedVideos? = withContext(Dispatchers.IO) {
        // For ALL/RECENTLY_UPLOADED try FEwhat_to_watch first; if YouTube returns 0 videos
        // (signed-out feedNudgeRenderer), fall back to a discovery search WITH continuation token.
        if (category == FeedCategory.ALL || category == FeedCategory.RECENTLY_UPLOADED) {
            val browsePayload = JsonObject().apply {
                add("context", buildWebContext())
                addProperty("browseId", "FEwhat_to_watch")
            }.toString()
            val browsed = executePaged(BROWSE_ENDPOINT, browsePayload, category)
            if (browsed != null && browsed.videos.isNotEmpty()) {
                return@withContext browsed
            }
            val discoveryQuery = if (category == FeedCategory.RECENTLY_UPLOADED) {
                "official video 2026"
            } else {
                "music official video"
            }
            val searchPayload = JsonObject().apply {
                add("context", buildWebContext())
                addProperty("query", discoveryQuery)
            }.toString()
            return@withContext executePaged(SEARCH_ENDPOINT, searchPayload, category)
        }

        if (category == FeedCategory.LIVE) {
            val payload = JsonObject().apply {
                add("context", buildWebContext())
                addProperty("query", "live now")
            }.toString()
            return@withContext executePaged(SEARCH_ENDPOINT, payload, category)
        }

        val payload = JsonObject().apply {
            add("context", buildWebContext())
            addProperty("query", category)
        }.toString()
        executePaged(SEARCH_ENDPOINT, payload, category)
    }

    suspend fun browseContinuation(token: String, category: String): InnertubePagedVideos? =
        withContext(Dispatchers.IO) {
            if (token.isBlank()) return@withContext null
            val payload = JsonObject().apply {
                add("context", buildWebContext())
                addProperty("continuation", token)
            }.toString()
            // Try /browse first, then /search if the token came from a discovery/category search query.
            val browsed = executePaged(BROWSE_ENDPOINT, payload, category)
            if (browsed != null && browsed.videos.isNotEmpty()) {
                return@withContext browsed
            }
            executePaged(SEARCH_ENDPOINT, payload, category)
        }

    fun parsePagedVideosResponse(rawJson: String, category: String): InnertubePagedVideos {
        return InnertubePagedVideos(
            videos = YouTubeJsonParser.parseVideosFromInitialData(rawJson, category),
            continuationToken = YouTubeJsonParser.extractContinuationToken(rawJson)
        )
    }

    private fun executePaged(
        endpoint: String,
        bodyJson: String,
        category: String
    ): InnertubePagedVideos? {
        if (adBlockEngine.shouldBlockRequest(endpoint, "https://www.youtube.com/", "xhr").shouldBlock) {
            return null
        }

        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", WEB_USER_AGENT)
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val client = okHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                parsePagedVideosResponse(raw, category)
            }
        }.getOrNull()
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
        const val BROWSE_ENDPOINT = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false"
        const val SEARCH_ENDPOINT = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
        private const val WEB_CLIENT_VERSION = "2.20250101.00.00"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
