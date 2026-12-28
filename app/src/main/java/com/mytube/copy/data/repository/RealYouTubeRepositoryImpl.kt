package com.mytube.copy.data.repository

import com.mytube.copy.data.scraper.HeadlessYouTubeEngine
import com.mytube.copy.data.scraper.YouTubeJsonParser
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live YouTube repository powered by [HeadlessYouTubeEngine] (shielded background WebView
 * sharing CookieManager sessions and Phase 3 ad-blocking) and [YouTubeJsonParser].
 *
 * Wrapped by [CachingYouTubeRepositoryImpl] for instant 0ms Room cache rendering.
 */
@Singleton
class RealYouTubeRepositoryImpl @Inject constructor(
    private val headlessEngine: HeadlessYouTubeEngine
) : YouTubeRepository {

    private val watchPageJsonCache = ConcurrentHashMap<String, String>()
    private val discoveredChannels = ConcurrentHashMap<String, ChannelItem>()

    override suspend fun getHomeFeed(category: String): List<VideoItem> {
        val targetUrl = when (category) {
            FeedCategory.ALL, FeedCategory.RECENTLY_UPLOADED -> "https://m.youtube.com/"
            FeedCategory.SUBSCRIPTIONS -> "https://m.youtube.com/feed/subscriptions"
            FeedCategory.LIVE -> "https://m.youtube.com/results?search_query=live+now"
            else -> "https://m.youtube.com/results?search_query=${encodeQuery(category)}"
        }

        val page = headlessEngine.extractPageData(targetUrl)
        val primary = YouTubeJsonParser.parseVideosFromInitialData(page.initialDataJson, category)
        val items = if (primary.isNotEmpty()) {
            primary
        } else {
            YouTubeJsonParser.parseVideosFromInitialData(page.domFallbackJson, category)
        }
        recordChannels(items)
        return items
    }

    override suspend fun searchVideos(query: String): List<VideoItem> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val url = "https://m.youtube.com/results?search_query=${encodeQuery(clean)}"
        val page = headlessEngine.extractPageData(url)
        val primary = YouTubeJsonParser.parseVideosFromInitialData(page.initialDataJson, FeedCategory.ALL)
        val items = if (primary.isNotEmpty()) {
            primary
        } else {
            YouTubeJsonParser.parseVideosFromInitialData(page.domFallbackJson, FeedCategory.ALL)
        }
        recordChannels(items)
        return items
    }

    override suspend fun getRelatedVideos(videoId: String): List<VideoItem> {
        val json = loadWatchPageJson(videoId) ?: return emptyList()
        return YouTubeJsonParser.parseVideosFromInitialData(json, FeedCategory.ALL)
            .filter { it.id != videoId }
            .also { recordChannels(it) }
    }

    override suspend fun getComments(videoId: String): List<CommentItem> {
        val json = watchPageJsonCache[videoId] ?: loadWatchPageJson(videoId) ?: return emptyList()
        return YouTubeJsonParser.parseCommentsFromInitialData(json)
    }

    override suspend fun getStreamData(videoId: String): StreamData {
        return headlessEngine.sniffVideoStream(videoId)
            ?: throw IOException("Timed out extracting live stream. Tap to retry.")
    }

    override suspend fun getChannels(): List<ChannelItem> {
        return discoveredChannels.values.toList()
    }

    private suspend fun loadWatchPageJson(videoId: String): String? {
        watchPageJsonCache[videoId]?.let { return it }
        val page = headlessEngine.extractPageData("https://m.youtube.com/watch?v=$videoId")
        val json = page.initialDataJson ?: page.domFallbackJson ?: return null
        if (watchPageJsonCache.size > 15) {
            watchPageJsonCache.clear()
        }
        watchPageJsonCache[videoId] = json
        return json
    }

    private fun recordChannels(items: List<VideoItem>) {
        items.forEach { video ->
            if (video.channelId.isNotBlank() && video.channelName.isNotBlank()) {
                discoveredChannels.putIfAbsent(
                    video.channelId,
                    ChannelItem(
                        id = video.channelId,
                        name = video.channelName,
                        handle = "@${video.channelName.lowercase().replace(" ", "")}",
                        avatarUrl = video.channelAvatarUrl,
                        subscriberCount = video.subscriberCount
                    )
                )
            }
        }
    }

    private fun encodeQuery(raw: String): String {
        return runCatching { URLEncoder.encode(raw, "UTF-8") }.getOrDefault(raw.replace(" ", "+"))
    }
}
