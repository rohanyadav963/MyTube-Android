package com.mytube.copy.data.repository

import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Primary remote data source backed by [ServiceList.YouTube] from `NewPipeExtractor`.
 *
 * Key design goals:
 * - Zero hidden WebViews, zero custom JSON scrapers, and zero ad-blocking filter lists.
 * - Uses YouTube Kiosk (`Trending`) + `SearchExtractor` with [Page] continuation tokens for infinite scroll.
 * - Picks the highest-quality H.264/MP4 `videoOnlyStream` (up to 1080p) + best `m4a`/`mp4a` [AudioStream]
 *   for crisp native Media3 ExoPlayer playback (`MergingMediaSource`), keeping muxed MP4 as fallback.
 * - If extraction fails (e.g., restricted label music track), returns `StreamData(useIFrameFallback = true)`
 *   so the player cleanly switches to `android-youtube-player` (`YouTubePlayerView`).
 */
@Singleton
class NewPipeYouTubeRepositoryImpl @Inject constructor() : YouTubeRepository {

    private val youtube = ServiceList.YouTube

    private val homeNextPages = ConcurrentHashMap<String, Page>()
    private val homeSources = ConcurrentHashMap<String, HomeFeedSource>()
    private val seenHomeIds = ConcurrentHashMap<String, MutableSet<String>>()

    private val searchNextPages = ConcurrentHashMap<String, Page>()
    private val seenSearchIds = ConcurrentHashMap<String, MutableSet<String>>()

    private val relatedCache = ConcurrentHashMap<String, List<VideoItem>>()
    private val commentsCache = ConcurrentHashMap<String, List<CommentItem>>()
    private val discoveredChannels = ConcurrentHashMap<String, ChannelItem>()

    private sealed interface HomeFeedSource {
        data object Kiosk : HomeFeedSource
        data class Search(val query: String) : HomeFeedSource
    }

    override suspend fun getHomeFeed(category: String): List<VideoItem> = withContext(Dispatchers.IO) {
        homeNextPages.remove(category)
        val seen = ConcurrentHashMap.newKeySet<String>()
        seenHomeIds[category] = seen

        val useKiosk = category == FeedCategory.ALL || category == FeedCategory.RECENTLY_UPLOADED
        if (useKiosk) {
            val kioskResult = runCatching {
                val extractor = youtube.kioskList.defaultKioskExtractor
                extractor.fetchPage()
                val page = extractor.initialPage
                val items = page.items.mapNotNull { it.toVideoItemOrNull(category) }
                    .filter { seen.add(it.id) }
                if (items.isNotEmpty()) {
                    homeSources[category] = HomeFeedSource.Kiosk
                    page.nextPage?.let { homeNextPages[category] = it }
                    recordChannels(page.items)
                }
                items
            }.getOrDefault(emptyList())

            if (kioskResult.isNotEmpty()) {
                return@withContext kioskResult
            }
        }

        val query = categoryToQuery(category)
        val searchItems = runCatching {
            val extractor = youtube.getSearchExtractor(query)
            extractor.fetchPage()
            val page = extractor.initialPage
            homeSources[category] = HomeFeedSource.Search(query)
            page.nextPage?.let { homeNextPages[category] = it }
            recordChannels(page.items)
            page.items.mapNotNull { it.toVideoItemOrNull(category) }
                .filter { seen.add(it.id) }
        }.getOrDefault(emptyList())

        searchItems
    }

    override suspend fun loadMoreHomeFeed(category: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val nextPage = homeNextPages.remove(category) ?: return@withContext emptyList()
        val source = homeSources[category] ?: return@withContext emptyList()
        val seen = seenHomeIds.getOrPut(category) { ConcurrentHashMap.newKeySet() }

        runCatching {
            val page = when (source) {
                HomeFeedSource.Kiosk -> youtube.kioskList.defaultKioskExtractor.getPage(nextPage)
                is HomeFeedSource.Search -> youtube.getSearchExtractor(source.query).getPage(nextPage)
            }
            page.nextPage?.let { homeNextPages[category] = it }
            recordChannels(page.items)
            page.items.mapNotNull { it.toVideoItemOrNull(category) }
                .filter { seen.add(it.id) }
        }.getOrDefault(emptyList())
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
                // Best case: crisp 1080p/720p H.264/MP4 + m4a/mp4a via Media3 MergingMediaSource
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

                // Progressive muxed MP4 fallback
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

                // Native HLS fallback (e.g., live streams)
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

                // No direct stream available — seamlessly hand off to official YouTube IFrame player
                else -> StreamData(
                    videoId = videoId,
                    videoUrl = url,
                    relatedVideos = related,
                    channelAvatarUrl = avatarUrl,
                    subscriberCount = subsText,
                    useIFrameFallback = true
                )
            }
        } catch (_: org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException) {
            StreamData(
                videoId = videoId,
                videoUrl = url,
                relatedVideos = relatedCache[videoId].orEmpty(),
                useIFrameFallback = true
            )
        } catch (_: org.schabi.newpipe.extractor.exceptions.ExtractionException) {
            StreamData(
                videoId = videoId,
                videoUrl = url,
                relatedVideos = relatedCache[videoId].orEmpty(),
                useIFrameFallback = true
            )
        } catch (_: Throwable) {
            // Strict copyright/label restriction or extraction error: seamless IFrame player fallback
            StreamData(
                videoId = videoId,
                videoUrl = url,
                relatedVideos = relatedCache[videoId].orEmpty(),
                useIFrameFallback = true
            )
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
        // Cap at 1080p for smooth mobile decoding and low RAM usage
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
            return streams.firstOrNull {
                stream ->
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
        val isLive = stream.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM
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

    private fun categoryToQuery(category: String): String = when (category) {
        FeedCategory.ALL -> "official music video trending"
        FeedCategory.TECH -> "technology review 2026"
        FeedCategory.GAMING -> "gaming highlights gameplay"
        FeedCategory.MUSIC -> "official music video hindi english"
        FeedCategory.LIVE -> "live news music stream"
        FeedCategory.PODCASTS -> "podcast full episode"
        FeedCategory.RECENTLY_UPLOADED -> "new viral videos today"
        FeedCategory.SUBSCRIPTIONS -> "trending subscriptions youtube"
        else -> category
    }

    companion object {
        fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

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
