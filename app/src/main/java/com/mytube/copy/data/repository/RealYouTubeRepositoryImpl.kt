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
 * v2.0.3 upgrades:
 * - Keeps feed/search pages loaded in the hidden WebView (`sleepAfter = false`) to power
 *   true infinite scroll pagination via [loadMoreHomeFeed] and [loadMoreSearchResults].
 * - Single-load [getStreamData] extracts streams + Up Next related videos + comments +
 *   watch-page channel avatar/subscribers together (eliminating 3-way WebView reload stalls).
 * - Deduplicates paginated items cleanly by `videoId`.
 */
@Singleton
class RealYouTubeRepositoryImpl @Inject constructor(
    private val headlessEngine: HeadlessYouTubeEngine
) : YouTubeRepository {

    private val watchPageJsonCache = ConcurrentHashMap<String, String>()
    private val relatedCache = ConcurrentHashMap<String, List<VideoItem>>()
    private val commentsCache = ConcurrentHashMap<String, List<CommentItem>>()
    private val discoveredChannels = ConcurrentHashMap<String, ChannelItem>()
    private val seenHomeIds = ConcurrentHashMap<String, MutableSet<String>>()
    private val seenSearchIds = ConcurrentHashMap<String, MutableSet<String>>()

    @Volatile
    private var lastHomeCategory: String? = null

    @Volatile
    private var lastHomeUrl: String? = null

    @Volatile
    private var lastSearchQuery: String? = null

    @Volatile
    private var lastSearchUrl: String? = null

    override suspend fun getHomeFeed(category: String): List<VideoItem> {
        val targetUrl = when (category) {
            FeedCategory.ALL, FeedCategory.RECENTLY_UPLOADED -> "https://m.youtube.com/"
            FeedCategory.SUBSCRIPTIONS -> "https://m.youtube.com/feed/subscriptions"
            FeedCategory.LIVE -> "https://m.youtube.com/results?search_query=live+now"
            else -> "https://m.youtube.com/results?search_query=${encodeQuery(category)}"
        }

        var usedUrl = targetUrl
        var items = extractVideosFrom(targetUrl, category, sleepAfter = false)

        // Signed-out m.youtube.com/ renders feedNudgeRenderer with zero videos.
        // Fall back to a live discovery query so fresh cold starts always show real videos.
        if (items.isEmpty() && (category == FeedCategory.ALL || category == FeedCategory.RECENTLY_UPLOADED)) {
            val discoveryQuery = if (category == FeedCategory.RECENTLY_UPLOADED) {
                "new+videos+today+tech+music"
            } else {
                "popular+videos+music+tech+gaming"
            }
            usedUrl = "https://m.youtube.com/results?search_query=$discoveryQuery"
            items = extractVideosFrom(usedUrl, category, sleepAfter = false)
        }

        lastHomeCategory = category
        lastHomeUrl = usedUrl
        seenHomeIds[category] = items.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
        recordChannels(items)
        return items
    }

    override suspend fun loadMoreHomeFeed(category: String): List<VideoItem> {
        val activeUrl = if (lastHomeCategory == category) lastHomeUrl else null
        val page = headlessEngine.scrollAndExtractMore(
            expectedUrlPrefix = activeUrl ?: "https://m.youtube.com/",
            waitMs = 2_000L
        )
        val parsed = YouTubeJsonParser.parseVideosFromInitialData(page.domFallbackJson, category)
        val seen = seenHomeIds.getOrPut(category) { ConcurrentHashMap.newKeySet() }
        val freshUnique = parsed.filter { seen.add(it.id) }
        recordChannels(freshUnique)
        return freshUnique
    }

    override suspend fun searchVideos(query: String): List<VideoItem> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val url = "https://m.youtube.com/results?search_query=${encodeQuery(clean)}"
        val items = extractVideosFrom(url, FeedCategory.ALL, sleepAfter = false)
        lastSearchQuery = clean
        lastSearchUrl = url
        seenSearchIds[clean] = items.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
        recordChannels(items)
        return items
    }

    override suspend fun loadMoreSearchResults(query: String): List<VideoItem> {
        val key = query.trim().ifBlank { lastSearchQuery.orEmpty() }
        if (key.isBlank()) return emptyList()
        val expectedPrefix = if (lastSearchQuery == key) lastSearchUrl else "https://m.youtube.com/results"
        val page = headlessEngine.scrollAndExtractMore(
            expectedUrlPrefix = expectedPrefix,
            waitMs = 2_000L
        )
        val parsed = YouTubeJsonParser.parseVideosFromInitialData(page.domFallbackJson, FeedCategory.ALL)
        val seen = seenSearchIds.getOrPut(key) { ConcurrentHashMap.newKeySet() }
        val freshUnique = parsed.filter { seen.add(it.id) }
        recordChannels(freshUnique)
        return freshUnique
    }

    override suspend fun getRelatedVideos(videoId: String): List<VideoItem> {
        relatedCache[videoId]?.takeIf { it.isNotEmpty() }?.let { return it }
        val json = loadWatchPageJson(videoId) ?: return emptyList()
        return YouTubeJsonParser.parseVideosFromInitialData(json, FeedCategory.ALL)
            .filter { it.id != videoId }
            .also {
                if (it.isNotEmpty()) relatedCache[videoId] = it
                recordChannels(it)
            }
    }

    override suspend fun getComments(videoId: String): List<CommentItem> {
        commentsCache[videoId]?.takeIf { it.isNotEmpty() }?.let { return it }
        val json = watchPageJsonCache[videoId] ?: loadWatchPageJson(videoId) ?: return emptyList()
        return YouTubeJsonParser.parseCommentsFromInitialData(json)
            .also { if (it.isNotEmpty()) commentsCache[videoId] = it }
    }

    override suspend fun getStreamData(videoId: String): StreamData {
        val result = headlessEngine.sniffVideoStreamWithMetadata(videoId)
        val page = result.watchPageData
        val combinedRelated = mergeRelatedVideos(videoId, page.initialDataJson, page.domFallbackJson)
        val parsedComments = YouTubeJsonParser.parseCommentsFromInitialData(page.initialDataJson)
        val ownerMetaFromJson = YouTubeJsonParser.parseWatchOwnerFromInitialData(page.initialDataJson)
        val ownerAvatar = page.ownerAvatarUrl.ifBlank { ownerMetaFromJson.avatarUrl }
        val ownerSubs = page.ownerSubscriberCount.ifBlank { ownerMetaFromJson.subscriberCount }

        if (page.initialDataJson != null) {
            if (watchPageJsonCache.size > 15) watchPageJsonCache.clear()
            watchPageJsonCache[videoId] = page.initialDataJson
        } else if (page.domFallbackJson != null) {
            if (watchPageJsonCache.size > 15) watchPageJsonCache.clear()
            watchPageJsonCache[videoId] = page.domFallbackJson
        }
        if (combinedRelated.isNotEmpty()) {
            relatedCache[videoId] = combinedRelated
            recordChannels(combinedRelated)
        }
        if (parsedComments.isNotEmpty()) {
            commentsCache[videoId] = parsedComments
        }

        val stream = result.streamData
            ?: throw IOException("Unable to load video stream right now. Please retry.")
        return stream.copy(
            relatedVideos = combinedRelated,
            comments = parsedComments,
            channelAvatarUrl = ownerAvatar,
            subscriberCount = ownerSubs
        )
    }

    override suspend fun getChannels(): List<ChannelItem> {
        return discoveredChannels.values.toList()
    }

    private fun mergeRelatedVideos(
        videoId: String,
        initialDataJson: String?,
        domFallbackJson: String?
    ): List<VideoItem> {
        val map = LinkedHashMap<String, VideoItem>()
        YouTubeJsonParser.parseVideosFromInitialData(initialDataJson, FeedCategory.ALL)
            .filter { it.id != videoId }
            .forEach { map.putIfAbsent(it.id, it) }
        YouTubeJsonParser.parseVideosFromInitialData(domFallbackJson, FeedCategory.ALL)
            .filter { it.id != videoId }
            .forEach { map.putIfAbsent(it.id, it) }
        return map.values.toList()
    }

    private suspend fun extractVideosFrom(
        url: String,
        category: String,
        sleepAfter: Boolean
    ): List<VideoItem> {
        val page = headlessEngine.extractPageData(url, sleepAfter = sleepAfter)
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
