package com.mytube.copy.data.repository

import com.mytube.copy.data.scraper.HeadlessYouTubeEngine
import com.mytube.copy.data.scraper.InnertubeFeedClient
import com.mytube.copy.data.scraper.InnertubeNextResolver
import com.mytube.copy.data.scraper.InnertubeStreamResolver
import com.mytube.copy.data.scraper.YouTubeJsonParser
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live YouTube repository combining:
 * 1. Direct PO-Token-free Innertube API resolvers ([InnertubeStreamResolver], [InnertubeNextResolver],
 *    and [InnertubeFeedClient]) for un-throttled `IOS` HLS playback and true unlimited
 *    `continuation` token pagination across Home, Search, and Watch "Up next".
 * 2. Shielded [HeadlessYouTubeEngine] fallback for cookie-authenticated personalized feeds
 *    or session-gated videos.
 */
@Singleton
class RealYouTubeRepositoryImpl @Inject constructor(
    private val headlessEngine: HeadlessYouTubeEngine,
    private val innertubeStreamResolver: InnertubeStreamResolver,
    private val innertubeNextResolver: InnertubeNextResolver,
    private val innertubeFeedClient: InnertubeFeedClient
) : YouTubeRepository {

    private val watchPageJsonCache = ConcurrentHashMap<String, String>()
    private val relatedCache = ConcurrentHashMap<String, List<VideoItem>>()
    private val commentsCache = ConcurrentHashMap<String, List<CommentItem>>()
    private val discoveredChannels = ConcurrentHashMap<String, ChannelItem>()
    private val seenHomeIds = ConcurrentHashMap<String, MutableSet<String>>()
    private val seenSearchIds = ConcurrentHashMap<String, MutableSet<String>>()
    private val seenRelatedIds = ConcurrentHashMap<String, MutableSet<String>>()

    private val homeContinuationTokens = ConcurrentHashMap<String, String>()
    private val searchContinuationTokens = ConcurrentHashMap<String, String>()
    private val relatedContinuationTokens = ConcurrentHashMap<String, String>()

    @Volatile
    private var lastHomeCategory: String? = null

    @Volatile
    private var lastHomeUrl: String? = null

    @Volatile
    private var lastSearchQuery: String? = null

    @Volatile
    private var lastSearchUrl: String? = null

    override suspend fun getHomeFeed(category: String): List<VideoItem> {
        homeContinuationTokens.remove(category)

        // Primary fast path: direct Innertube /browse or discovery /search WITH continuation token
        if (category != FeedCategory.SUBSCRIPTIONS) {
            val paged = innertubeFeedClient.browseHome(category)
            if (paged != null && paged.videos.isNotEmpty()) {
                paged.continuationToken?.takeIf { it.isNotBlank() }?.let {
                    homeContinuationTokens[category] = it
                }
                lastHomeCategory = category
                lastHomeUrl = "https://m.youtube.com/"
                seenHomeIds[category] = paged.videos.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
                recordChannels(paged.videos)
                return paged.videos
            }
        }

        // Secondary fallback: shielded headless WebView (used for cookie-authenticated Subscriptions or fallback)
        val targetUrl = when (category) {
            FeedCategory.ALL, FeedCategory.RECENTLY_UPLOADED -> "https://m.youtube.com/"
            FeedCategory.SUBSCRIPTIONS -> "https://m.youtube.com/feed/subscriptions"
            FeedCategory.LIVE -> "https://m.youtube.com/results?search_query=live+now"
            else -> "https://m.youtube.com/results?search_query=${encodeQuery(category)}"
        }

        var usedUrl = targetUrl
        var page = headlessEngine.extractPageData(targetUrl, sleepAfter = false)
        var items = parseFromPage(page, category)

        if (items.isEmpty() && (category == FeedCategory.ALL || category == FeedCategory.RECENTLY_UPLOADED)) {
            val discoveryQuery = if (category == FeedCategory.RECENTLY_UPLOADED) {
                "new+videos+today+tech+music"
            } else {
                "popular+videos+music+tech+gaming"
            }
            usedUrl = "https://m.youtube.com/results?search_query=$discoveryQuery"
            page = headlessEngine.extractPageData(usedUrl, sleepAfter = false)
            items = parseFromPage(page, category)
        }

        YouTubeJsonParser.extractContinuationToken(page.initialDataJson)?.let {
            homeContinuationTokens[category] = it
        }
        lastHomeCategory = category
        lastHomeUrl = usedUrl
        seenHomeIds[category] = items.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
        recordChannels(items)
        return items
    }

    override suspend fun loadMoreHomeFeed(category: String): List<VideoItem> {
        val token = homeContinuationTokens[category]
        if (!token.isNullOrBlank()) {
            val paged = innertubeFeedClient.browseContinuation(token, category)
            if (paged != null) {
                if (!paged.continuationToken.isNullOrBlank()) {
                    homeContinuationTokens[category] = paged.continuationToken
                } else {
                    homeContinuationTokens.remove(category)
                }
                val seen = seenHomeIds.getOrPut(category) { ConcurrentHashMap.newKeySet() }
                val freshUnique = paged.videos.filter { seen.add(it.id) }
                if (freshUnique.isNotEmpty()) {
                    recordChannels(freshUnique)
                    return freshUnique
                }
            }
        }

        // Secondary fallback: scroll hidden WebView if continuation token unavailable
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
        searchContinuationTokens.remove(clean)

        // Primary fast path: direct Innertube /search WITH continuation token
        val paged = innertubeFeedClient.search(clean)
        if (paged != null && paged.videos.isNotEmpty()) {
            paged.continuationToken?.takeIf { it.isNotBlank() }?.let {
                searchContinuationTokens[clean] = it
            }
            lastSearchQuery = clean
            lastSearchUrl = "https://m.youtube.com/results?search_query=${encodeQuery(clean)}"
            seenSearchIds[clean] = paged.videos.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
            recordChannels(paged.videos)
            return paged.videos
        }

        val url = "https://m.youtube.com/results?search_query=${encodeQuery(clean)}"
        val page = headlessEngine.extractPageData(url, sleepAfter = false)
        val items = parseFromPage(page, FeedCategory.ALL)
        YouTubeJsonParser.extractContinuationToken(page.initialDataJson)?.let {
            searchContinuationTokens[clean] = it
        }
        lastSearchQuery = clean
        lastSearchUrl = url
        seenSearchIds[clean] = items.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
        recordChannels(items)
        return items
    }

    override suspend fun loadMoreSearchResults(query: String): List<VideoItem> {
        val key = query.trim().ifBlank { lastSearchQuery.orEmpty() }
        if (key.isBlank()) return emptyList()

        val token = searchContinuationTokens[key]
        if (!token.isNullOrBlank()) {
            val paged = innertubeFeedClient.searchContinuation(token)
            if (paged != null) {
                if (!paged.continuationToken.isNullOrBlank()) {
                    searchContinuationTokens[key] = paged.continuationToken
                } else {
                    searchContinuationTokens.remove(key)
                }
                val seen = seenSearchIds.getOrPut(key) { ConcurrentHashMap.newKeySet() }
                val freshUnique = paged.videos.filter { seen.add(it.id) }
                if (freshUnique.isNotEmpty()) {
                    recordChannels(freshUnique)
                    return freshUnique
                }
            }
        }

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
        val next = innertubeNextResolver.fetchNext(videoId)
        if (next != null && next.relatedVideos.isNotEmpty()) {
            next.continuationToken?.takeIf { it.isNotBlank() }?.let {
                relatedContinuationTokens[videoId] = it
            }
            seenRelatedIds[videoId] = next.relatedVideos.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
            relatedCache[videoId] = next.relatedVideos
            if (next.comments.isNotEmpty()) commentsCache[videoId] = next.comments
            recordChannels(next.relatedVideos)
            return next.relatedVideos
        }
        val json = loadWatchPageJson(videoId) ?: return emptyList()
        YouTubeJsonParser.extractRelatedContinuationToken(json)?.let {
            relatedContinuationTokens[videoId] = it
        }
        return YouTubeJsonParser.parseVideosFromInitialData(json, FeedCategory.ALL)
            .filter { it.id != videoId }
            .also {
                if (it.isNotEmpty()) {
                    seenRelatedIds[videoId] = it.mapTo(ConcurrentHashMap.newKeySet()) { v -> v.id }
                    relatedCache[videoId] = it
                }
                recordChannels(it)
            }
    }

    override suspend fun loadMoreRelatedVideos(videoId: String): List<VideoItem> {
        val token = relatedContinuationTokens[videoId] ?: return emptyList()
        val next = innertubeNextResolver.fetchMoreRelated(videoId, token) ?: return emptyList()
        if (!next.continuationToken.isNullOrBlank()) {
            relatedContinuationTokens[videoId] = next.continuationToken
        } else {
            relatedContinuationTokens.remove(videoId)
        }
        val seen = seenRelatedIds.getOrPut(videoId) { ConcurrentHashMap.newKeySet() }
        seen.add(videoId)
        val freshUnique = next.relatedVideos.filter { seen.add(it.id) }
        if (freshUnique.isNotEmpty()) {
            val merged = (relatedCache[videoId].orEmpty() + freshUnique).distinctBy { it.id }
            relatedCache[videoId] = merged
            recordChannels(freshUnique)
        }
        return freshUnique
    }

    override suspend fun getComments(videoId: String): List<CommentItem> {
        commentsCache[videoId]?.takeIf { it.isNotEmpty() }?.let { return it }
        val json = watchPageJsonCache[videoId] ?: loadWatchPageJson(videoId) ?: return emptyList()
        return YouTubeJsonParser.parseCommentsFromInitialData(json)
            .also { if (it.isNotEmpty()) commentsCache[videoId] = it }
    }

    override suspend fun getStreamData(videoId: String): StreamData {
        // Primary fast path: un-throttled IOS HLS /player + /next concurrently
        val (innertubeStream, innertubeNext) = coroutineScope {
            val streamDef = async { innertubeStreamResolver.resolveStream(videoId) }
            val nextDef = async { innertubeNextResolver.fetchNext(videoId) }
            streamDef.await() to nextDef.await()
        }

        if (innertubeNext != null) {
            if (!innertubeNext.continuationToken.isNullOrBlank()) {
                relatedContinuationTokens[videoId] = innertubeNext.continuationToken
            }
            if (innertubeNext.relatedVideos.isNotEmpty()) {
                seenRelatedIds[videoId] = innertubeNext.relatedVideos.mapTo(ConcurrentHashMap.newKeySet()) { it.id }
                relatedCache[videoId] = innertubeNext.relatedVideos
                recordChannels(innertubeNext.relatedVideos)
            }
            if (innertubeNext.comments.isNotEmpty()) {
                commentsCache[videoId] = innertubeNext.comments
            }
        }

        if (innertubeStream != null) {
            return innertubeStream.copy(
                relatedVideos = innertubeNext?.relatedVideos.orEmpty(),
                comments = innertubeNext?.comments.orEmpty(),
                channelAvatarUrl = innertubeNext?.channelAvatarUrl.orEmpty(),
                subscriberCount = innertubeNext?.subscriberCount.orEmpty()
            )
        }

        // Secondary fallback: shielded headless WebView sniffer (uses authenticated CookieManager session).
        val result = headlessEngine.sniffVideoStreamWithMetadata(videoId)
        val page = result.watchPageData
        val combinedRelated = (innertubeNext?.relatedVideos.orEmpty().ifEmpty {
            mergeRelatedVideos(videoId, page.initialDataJson, page.domFallbackJson)
        })
        val parsedComments = innertubeNext?.comments.orEmpty().ifEmpty {
            YouTubeJsonParser.parseCommentsFromInitialData(page.initialDataJson)
        }
        val ownerMetaFromJson = YouTubeJsonParser.parseWatchOwnerFromInitialData(page.initialDataJson)
        val ownerAvatar = innertubeNext?.channelAvatarUrl?.ifBlank { null }
            ?: page.ownerAvatarUrl.ifBlank { ownerMetaFromJson.avatarUrl }
        val ownerSubs = innertubeNext?.subscriberCount?.ifBlank { null }
            ?: page.ownerSubscriberCount.ifBlank { ownerMetaFromJson.subscriberCount }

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

    private fun parseFromPage(
        page: com.mytube.copy.data.scraper.ExtractedPageData,
        category: String
    ): List<VideoItem> {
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
