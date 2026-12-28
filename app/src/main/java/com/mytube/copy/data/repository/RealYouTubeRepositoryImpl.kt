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
 * Live YouTube repository powered by [HeadlessYouTubeEngine] and [YouTubeJsonParser].
 *
 * Includes v2.0.2 signed-out discovery fallback: when `https://m.youtube.com/` returns
 * YouTube's empty `feedNudgeRenderer` (signed-out cold start), automatically fetches live
 * popular videos so the Home feed is always populated with real YouTube content.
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

        var items = extractVideosFrom(targetUrl, category)

        // Signed-out m.youtube.com/ renders feedNudgeRenderer with zero videos.
        // Fall back to a live discovery query so fresh cold starts always show real videos.
        if (items.isEmpty() && (category == FeedCategory.ALL || category == FeedCategory.RECENTLY_UPLOADED)) {
            val discoveryQuery = if (category == FeedCategory.RECENTLY_UPLOADED) {
                "new+videos+today+tech+music"
            } else {
                "popular+videos+music+tech+gaming"
            }
            items = extractVideosFrom("https://m.youtube.com/results?search_query=$discoveryQuery", category)
        }

        recordChannels(items)
        return items
    }

    override suspend fun searchVideos(query: String): List<VideoItem> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val items = extractVideosFrom(
            "https://m.youtube.com/results?search_query=${encodeQuery(clean)}",
            FeedCategory.ALL
        )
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
            ?: throw IOException("Unable to load video stream right now. Please retry.")
    }

    override suspend fun getChannels(): List<ChannelItem> {
        return discoveredChannels.values.toList()
    }

    private suspend fun extractVideosFrom(url: String, category: String): List<VideoItem> {
        val page = headlessEngine.extractPageData(url)
        val primary = YouTubeJsonParser.parseVideosFromInitialData(page.initialDataJson, category)
        return if (primary.isNotEmpty()) {
            primary
        } else {
            YouTubeJsonParser.parseVideosFromInitialData(page.domFallbackJson, category)
        }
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
