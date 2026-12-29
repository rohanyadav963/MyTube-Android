package com.mytube.copy.data.repository

import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Curated `NewPipeExtractor` repository for MyTube v3.2.2:
 * - Home Feed (`All`) merges and deterministically shuffles fresh videos across Tech, AI,
 *   and Cybersecurity queries with per-query [Page] continuation tokens for infinite scroll.
 * - Stream URLs are NEVER cached across sessions so expired `googlevideo.com` URLs can always
 *   be freshly re-extracted mid-playback for unlimited continuous watch time.
 * - Exposes [resetConnectionPool] to evict throttled HTTP/2 sockets before recovery.
 * - Any extraction failure falls back cleanly to `android-youtube-player` (`useIFrameFallback = true`).
 */
@Singleton
class NewPipeYouTubeRepositoryImpl private constructor(
    private val okHttpClient: OkHttpClient?,
    @Suppress("UNUSED_PARAMETER") marker: Boolean
) : YouTubeRepository {

    @Inject
    constructor(okHttpClient: OkHttpClient) : this(okHttpClient = okHttpClient, marker = false)

    constructor() : this(okHttpClient = null, marker = true)

    override fun resetConnectionPool() {
        runCatching { okHttpClient?.connectionPool?.evictAll() }
    }

    private val youtube = ServiceList.YouTube

    // Multi-query continuation state per home category
    private val homeQueryPages = ConcurrentHashMap<String, ConcurrentHashMap<String, Page>>()
    private val homePageCounter = ConcurrentHashMap<String, Int>()
    private val seenHomeIds = ConcurrentHashMap<String, MutableSet<String>>()

    private val searchNextPages = ConcurrentHashMap<String, Page>()
    private val seenSearchIds = ConcurrentHashMap<String, MutableSet<String>>()

    private val relatedCache = ConcurrentHashMap<String, List<VideoItem>>()
    private val commentsCache = ConcurrentHashMap<String, List<CommentItem>>()
    private val discoveredChannels = ConcurrentHashMap<String, ChannelItem>()

    override suspend fun getHomeFeed(category: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val queries = queriesForCategory(category)
        val pageMap = ConcurrentHashMap<String, Page>()
        homeQueryPages[category] = pageMap
        homePageCounter[category] = 0
        val seen = ConcurrentHashMap.newKeySet<String>()
        seenHomeIds[category] = seen

        val buckets = coroutineScope {
            queries.map { query ->
                async {
                    runCatching {
                        val extractor = youtube.getSearchExtractor(query)
                        extractor.fetchPage()
                        val page = extractor.initialPage
                        page.nextPage?.let { pageMap[query] = it }
                        recordChannels(page.items)
                        page.items.mapNotNull { it.toVideoItemOrNull(category) }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll()
        }

        val merged = mergeAndShuffleDeterministically(
            buckets = buckets,
            seed = curatedSeed(category, pageIndex = 0)
        )
        merged.filter { seen.add(it.id) }
    }

    override suspend fun loadMoreHomeFeed(category: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val pageMap = homeQueryPages[category] ?: return@withContext emptyList()
        if (pageMap.isEmpty()) return@withContext emptyList()
        val seen = seenHomeIds.getOrPut(category) { ConcurrentHashMap.newKeySet() }
        val nextIndex = (homePageCounter[category] ?: 0) + 1
        homePageCounter[category] = nextIndex

        val pendingQueries = pageMap.entries.toList()
        val buckets = coroutineScope {
            pendingQueries.map { (query, token) ->
                async {
                    pageMap.remove(query)
                    runCatching {
                        val page = youtube.getSearchExtractor(query).getPage(token)
                        page.nextPage?.let { pageMap[query] = it }
                        recordChannels(page.items)
                        page.items.mapNotNull { it.toVideoItemOrNull(category) }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll()
        }

        val merged = mergeAndShuffleDeterministically(
            buckets = buckets,
            seed = curatedSeed(category, pageIndex = nextIndex)
        )
        merged.filter { seen.add(it.id) }
    }

    override suspend fun searchVideos(query: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()

        searchNextPages.remove(clean)
        val seen = ConcurrentHashMap.newKeySet<String>()
        seenSearchIds[clean] = seen

        runCatching {
            val extractor = youtube.getSearchExtractor(clean)
            extractor.fetchPage()
            val page = extractor.initialPage
            page.nextPage?.let { searchNextPages[clean] = it }
            recordChannels(page.items)
            page.items.mapNotNull { it.toVideoItemOrNull(FeedCategory.ALL) }
                .filter { seen.add(it.id) }
        }.getOrDefault(emptyList())
    }

    override suspend fun loadMoreSearchResults(query: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val nextPage = searchNextPages.remove(clean) ?: return@withContext emptyList()
        val seen = seenSearchIds.getOrPut(clean) { ConcurrentHashMap.newKeySet() }

        runCatching {
            val page = youtube.getSearchExtractor(clean).getPage(nextPage)
            page.nextPage?.let { searchNextPages[clean] = it }
            recordChannels(page.items)
            page.items.mapNotNull { it.toVideoItemOrNull(FeedCategory.ALL) }
                .filter { seen.add(it.id) }
        }.getOrDefault(emptyList())
    }

    override suspend fun getRelatedVideos(videoId: String): List<VideoItem> = withContext(Dispatchers.IO) {
        relatedCache[videoId]?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        runCatching {
            val info = StreamInfo.getInfo(youtube, watchUrl(videoId))
            val related = info.relatedItems
                .mapNotNull { it.toVideoItemOrNull(FeedCategory.ALL) }
                .filter { it.id != videoId }
                .distinctBy { it.id }
            if (related.isNotEmpty()) {
                relatedCache[videoId] = related
                recordChannels(info.relatedItems)
            }
            related
        }.getOrDefault(emptyList())
    }

    override suspend fun loadMoreRelatedVideos(videoId: String): List<VideoItem> = emptyList()

    override suspend fun getComments(videoId: String): List<CommentItem> = withContext(Dispatchers.IO) {
        commentsCache[videoId]?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        runCatching {
            val extractor = youtube.getCommentsExtractor(watchUrl(videoId))
            extractor.fetchPage()
            val items = extractor.initialPage.items
                .filterIsInstance<CommentsInfoItem>()
                .mapNotNull { it.toCommentItemOrNull() }
            if (items.isNotEmpty()) {
                commentsCache[videoId] = items
            }
            items
        }.getOrDefault(emptyList())
    }

    /**
     * Always extracts fresh, uncached signed stream URLs so mid-playback `403` expiry
     * recovery works reliably for 2–3+ hour lectures and podcasts.
     */
    override suspend fun getStreamData(videoId: String): StreamData = withContext(Dispatchers.IO) {
        val url = watchUrl(videoId)
        try {
            val extractor = youtube.getStreamExtractor(url)
            extractor.fetchPage()

            val related = extractor.relatedItems?.items
                ?.mapNotNull { it.toVideoItemOrNull(FeedCategory.ALL) }
                ?.filter { it.id != videoId }
                ?.distinctBy { it.id }
                .orEmpty()
            if (related.isNotEmpty()) {
                relatedCache[videoId] = related
            }

            val avatarUrl = extractor.uploaderAvatars
                .maxByOrNull { it.height }
                ?.url
                .orEmpty()
            val subsText = formatSubscriberCount(extractor.uploaderSubscriberCount)

            val bestVideoOnly = selectBestMp4VideoStream(extractor.videoOnlyStreams)
            val bestAudio = selectBestAudioStream(extractor.audioStreams)
            val bestMuxed = selectBestMuxedStream(extractor.videoStreams)
            val hlsUrl = extractor.hlsUrl.takeIf { !it.isNullOrBlank() }

            val qualityLabels = buildQualityList(extractor.videoOnlyStreams + extractor.videoStreams)

            when {
                bestVideoOnly != null && bestAudio != null -> StreamData(
                    videoId = videoId,
                    videoUrl = bestVideoOnly.content,
                    audioUrl = bestAudio.content,
                    fallbackMuxedUrl = bestMuxed?.content ?: hlsUrl,
                    qualities = qualityLabels,
                    captionsAvailable = extractor.subtitlesDefault.isNotEmpty(),
                    relatedVideos = related,
                    channelAvatarUrl = avatarUrl,
                    subscriberCount = subsText,
                    useIFrameFallback = false
                )
                bestMuxed != null -> StreamData(
                    videoId = videoId,
                    videoUrl = bestMuxed.content,
                    audioUrl = null,
                    fallbackMuxedUrl = hlsUrl,
                    qualities = qualityLabels,
                    captionsAvailable = extractor.subtitlesDefault.isNotEmpty(),
                    relatedVideos = related,
                    channelAvatarUrl = avatarUrl,
                    subscriberCount = subsText,
                    useIFrameFallback = false
                )
                hlsUrl != null -> StreamData(
                    videoId = videoId,
                    videoUrl = hlsUrl,
                    audioUrl = null,
                    qualities = qualityLabels,
                    captionsAvailable = extractor.subtitlesDefault.isNotEmpty(),
                    relatedVideos = related,
                    channelAvatarUrl = avatarUrl,
                    subscriberCount = subsText,
                    useIFrameFallback = false
                )
                else -> StreamData(
                    videoId = videoId,
                    videoUrl = url,
                    relatedVideos = related,
                    channelAvatarUrl = avatarUrl,
                    subscriberCount = subsText,
                    useIFrameFallback = true
                )
            }
        } catch (_: ContentNotAvailableException) {
            StreamData(videoId = videoId, videoUrl = url, relatedVideos = relatedCache[videoId].orEmpty(), useIFrameFallback = true)
        } catch (_: ExtractionException) {
            StreamData(videoId = videoId, videoUrl = url, relatedVideos = relatedCache[videoId].orEmpty(), useIFrameFallback = true)
        } catch (_: Throwable) {
            StreamData(videoId = videoId, videoUrl = url, relatedVideos = relatedCache[videoId].orEmpty(), useIFrameFallback = true)
        }
    }

    override suspend fun getChannels(): List<ChannelItem> = discoveredChannels.values.toList()

    private fun selectBestMp4VideoStream(streams: List<VideoStream>): VideoStream? {
        val progressiveMp4 = streams.filter { stream ->
            stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                !stream.content.isNullOrBlank() &&
                stream.format?.suffix.equals("mp4", ignoreCase = true)
        }
        if (progressiveMp4.isEmpty()) return null
        val under1080 = progressiveMp4.filter { it.height in 144..1080 }
        return (under1080.ifEmpty { progressiveMp4 }).maxByOrNull { it.height }
    }

    private fun selectBestMuxedStream(streams: List<VideoStream>): VideoStream? {
        val muxedMp4 = streams.filter { stream ->
            stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                !stream.content.isNullOrBlank() &&
                stream.format?.suffix.equals("mp4", ignoreCase = true)
        }
        if (muxedMp4.isEmpty()) {
            return streams.firstOrNull { stream ->
                stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !stream.content.isNullOrBlank()
            }
        }
        return muxedMp4.maxByOrNull { it.height }
    }

    private fun selectBestAudioStream(streams: List<AudioStream>): AudioStream? {
        val progressive = streams.filter { stream ->
            stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !stream.content.isNullOrBlank()
        }
        val m4a = progressive.filter { stream ->
            val mime = stream.format?.mimeType.orEmpty().lowercase(Locale.US)
            val suffix = stream.format?.suffix.orEmpty().lowercase(Locale.US)
            mime.contains("mp4") || suffix == "m4a" || suffix == "mp4"
        }
        return (m4a.ifEmpty { progressive }).maxByOrNull { it.averageBitrate }
    }

    private fun buildQualityList(streams: List<VideoStream>): List<String> {
        val heights = streams
            .map { it.height }
            .filter { it in 144..1080 }
            .toSortedSet(compareByDescending { it })
            .map { "${it}p" }
        return listOf("Auto") + heights.ifEmpty { listOf("1080p", "720p", "480p", "360p") }
    }

    private fun InfoItem.toVideoItemOrNull(category: String): VideoItem? {
        val stream = this as? StreamInfoItem ?: return null
        val id = extractVideoId(stream.url) ?: return null
        val thumb = stream.thumbnails.maxByOrNull { it.width }?.url
            ?: "https://i.ytimg.com/vi/$id/hq720.jpg"
        val avatar = stream.uploaderAvatars.maxByOrNull { it.height }?.url.orEmpty()
        val isLive = stream.streamType == StreamType.LIVE_STREAM
        val durationStr = if (isLive) "LIVE" else formatDuration(stream.duration)
        val channelName = stream.uploaderName?.takeIf { it.isNotBlank() } ?: "YouTube"
        val channelId = stream.uploaderUrl
            ?.substringAfterLast("/")
            ?.takeIf { it.isNotBlank() }
            ?: "ch_${channelName.hashCode()}"
        val views = formatViews(stream.viewCount, isLive)
        val uploaded = stream.textualUploadDate ?: stream.uploadDate?.offsetDateTime()?.toLocalDate()?.toString().orEmpty()

        return VideoItem(
            id = id,
            title = stream.name.orEmpty(),
            thumbnailUrl = thumb,
            duration = durationStr,
            viewsText = views,
            uploadedAt = uploaded,
            channelId = channelId,
            channelName = channelName,
            channelAvatarUrl = avatar,
            subscriberCount = "",
            isLive = isLive,
            isShort = stream.isShortFormContent,
            description = stream.shortDescription.orEmpty(),
            likeCount = 0L,
            category = category
        )
    }

    private fun CommentsInfoItem.toCommentItemOrNull(): CommentItem? {
        val text = commentText?.content?.trim().orEmpty()
        if (text.isEmpty()) return null
        return CommentItem(
            id = commentId ?: "${uploaderName}_${text.hashCode()}",
            authorName = uploaderName?.takeIf { it.isNotBlank() } ?: "Viewer",
            authorAvatarUrl = uploaderAvatars.maxByOrNull { it.height }?.url.orEmpty(),
            text = text,
            timeAgo = textualUploadDate.orEmpty(),
            likeCount = likeCount.coerceAtLeast(0),
            replyCount = replyCount.coerceAtLeast(0)
        )
    }

    private fun recordChannels(items: List<InfoItem>) {
        items.forEach { item ->
            when (item) {
                is ChannelInfoItem -> {
                    val id = item.url.substringAfterLast("/").ifBlank { item.name }
                    discoveredChannels.putIfAbsent(
                        id,
                        ChannelItem(
                            id = id,
                            name = item.name,
                            handle = "@${item.name.lowercase(Locale.US).replace(" ", "")}",
                            avatarUrl = item.thumbnails.maxByOrNull { it.height }?.url.orEmpty(),
                            subscriberCount = formatSubscriberCount(item.subscriberCount)
                        )
                    )
                }
                is StreamInfoItem -> {
                    val name = item.uploaderName?.takeIf { it.isNotBlank() } ?: return@forEach
                    val id = item.uploaderUrl?.substringAfterLast("/")?.ifBlank { name } ?: name
                    discoveredChannels.putIfAbsent(
                        id,
                        ChannelItem(
                            id = id,
                            name = name,
                            handle = "@${name.lowercase(Locale.US).replace(" ", "")}",
                            avatarUrl = item.uploaderAvatars.maxByOrNull { it.height }?.url.orEmpty(),
                            subscriberCount = ""
                        )
                    )
                }
            }
        }
    }

    companion object {
        fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

        fun queriesForCategory(category: String): List<String> = when (category) {
            FeedCategory.ALL -> FeedCategory.curatedAllQueries
            FeedCategory.AI_LLMS -> listOf("artificial intelligence LLM tutorial news")
            FeedCategory.CYBERSECURITY -> listOf("cybersecurity ethical hacking tutorial")
            FeedCategory.PROGRAMMING -> listOf("software engineering system design coding")
            FeedCategory.TECH_NEWS -> listOf("tech news AI developer updates 2026")
            FeedCategory.TECH_PODCASTS -> listOf("tech AI engineering podcast full episode")
            FeedCategory.SUBSCRIPTIONS -> listOf("software engineering cybersecurity AI latest")
            else -> listOf(category)
        }

        /**
         * Deduplicates videos across curated topic buckets by `id` and shuffles
         * deterministically so the feed stays balanced and reproducible per seed.
         */
        fun mergeAndShuffleDeterministically(
            buckets: List<List<VideoItem>>,
            seed: Long
        ): List<VideoItem> {
            val unique = LinkedHashMap<String, VideoItem>()
            buckets.forEach { bucket ->
                bucket.forEach { item ->
                    if (item.id.isNotBlank()) {
                        unique.putIfAbsent(item.id, item)
                    }
                }
            }
            return unique.values.toList().shuffled(Random(seed))
        }

        private fun curatedSeed(category: String, pageIndex: Int): Long {
            val dayBucket = System.currentTimeMillis() / (1000L * 60L * 60L * 6L)
            return category.hashCode().toLong() * 31L + pageIndex * 17L + dayBucket
        }

        fun extractVideoId(url: String?): String? {
            if (url.isNullOrBlank()) return null
            val patterns = listOf(
                Regex("[?&]v=([a-zA-Z0-9_-]{8,16})"),
                Regex("youtu\\.be/([a-zA-Z0-9_-]{8,16})"),
                Regex("/shorts/([a-zA-Z0-9_-]{8,16})")
            )
            return patterns.firstNotNullOfOrNull { regex ->
                regex.find(url)?.groupValues?.getOrNull(1)
            }
        }

        fun formatDuration(seconds: Long): String {
            if (seconds <= 0L) return ""
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            return if (h > 0) {
                String.format(Locale.US, "%d:%02d:%02d", h, m, s)
            } else {
                String.format(Locale.US, "%d:%02d", m, s)
            }
        }

        fun formatViews(viewCount: Long, isLive: Boolean): String {
            if (isLive) return "Watching live"
            if (viewCount < 0L) return ""
            return when {
                viewCount >= 1_000_000_000L -> String.format(Locale.US, "%.1fB views", viewCount / 1_000_000_000.0)
                viewCount >= 1_000_000L -> String.format(Locale.US, "%.1fM views", viewCount / 1_000_000.0)
                viewCount >= 1_000L -> String.format(Locale.US, "%.1fK views", viewCount / 1_000.0)
                else -> "$viewCount views"
            }
        }

        fun formatSubscriberCount(count: Long): String {
            if (count <= 0L) return ""
            return when {
                count >= 1_000_000L -> String.format(Locale.US, "%.1fM subscribers", count / 1_000_000.0)
                count >= 1_000L -> String.format(Locale.US, "%.1fK subscribers", count / 1_000.0)
                else -> "$count subscribers"
            }
        }
    }
}
