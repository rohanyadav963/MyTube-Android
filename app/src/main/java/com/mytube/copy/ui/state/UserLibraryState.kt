package com.mytube.copy.ui.state

import com.mytube.copy.data.local.MockCatalogData
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reactive state store for Subscriptions, Watch History, Liked/Disliked Videos,
 * Watch Later, Watch Progress, Not Interested dismissals, and Search History.
 * Backed by Room via [UserLibraryPersistence] so user actions survive app restarts.
 */
data class UserLibrarySnapshot(
    val subscribedChannelIds: Set<String> = DEFAULT_SUBSCRIBED_CHANNEL_IDS,
    val likedVideoIds: Set<String> = emptySet(),
    val likedVideos: List<VideoItem> = emptyList(),
    val dislikedVideoIds: Set<String> = emptySet(),
    val watchLaterVideos: List<VideoItem> = emptyList(),
    val watchHistory: List<VideoItem> = emptyList(),
    val watchProgressByVideoId: Map<String, Float> = emptyMap(),
    val lastPositionMsByVideoId: Map<String, Long> = emptyMap(),
    val hiddenVideoIds: Set<String> = emptySet(),
    val recentSearches: List<String> = DEFAULT_RECENT_SEARCHES
) {
    companion object {
        val DEFAULT_SUBSCRIBED_CHANNEL_IDS = setOf(
            "ch_android_lab",
            "ch_silicon_daily",
            "ch_pixel_quest",
            "ch_midnight_vinyl",
            "ch_deep_stack"
        )
        val DEFAULT_RECENT_SEARCHES = listOf(
            "Jetpack Compose Media3",
            "Snapdragon 8 Elite",
            "lofi hip hop radio",
            "Elden Ring level 1",
            "Kotlin Coroutines"
        )
    }
}

@Singleton
class UserLibraryStore internal constructor(
    private val persistence: UserLibraryPersistence?,
    private val scope: CoroutineScope
) {
    @Inject
    constructor(persistence: UserLibraryPersistence) : this(
        persistence = persistence,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    /** Lightweight in-memory store constructor for unit tests. */
    constructor() : this(
        persistence = null,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    )

    private val _state = MutableStateFlow(UserLibrarySnapshot())
    val state: StateFlow<UserLibrarySnapshot> = _state.asStateFlow()

    init {
        if (persistence != null) {
            scope.launch {
                persistence.seedDefaultsIfEmpty(
                    defaultChannelIds = UserLibrarySnapshot.DEFAULT_SUBSCRIBED_CHANNEL_IDS,
                    defaultSearches = UserLibrarySnapshot.DEFAULT_RECENT_SEARCHES
                )
            }
            scope.launch {
                persistence.observeAll().collect { persisted ->
                    _state.update { current ->
                        current.copy(
                            subscribedChannelIds = persisted.subscribedChannelIds,
                            likedVideoIds = persisted.likedVideos.map { it.id }.toSet(),
                            likedVideos = persisted.likedVideos,
                            watchLaterVideos = persisted.watchLaterVideos,
                            watchHistory = persisted.watchHistory,
                            watchProgressByVideoId = persisted.watchProgressByVideoId,
                            lastPositionMsByVideoId = persisted.lastPositionMsByVideoId,
                            recentSearches = persisted.recentSearches
                        )
                    }
                }
            }
        }
    }

    fun toggleSubscription(channelId: String, channel: ChannelItem? = null) {
        val resolvedChannel = channel ?: MockCatalogData.channels.firstOrNull { it.id == channelId }
            ?: ChannelItem(
                id = channelId,
                name = channelId,
                handle = "@$channelId",
                avatarUrl = "",
                subscriberCount = ""
            )
        var nowSubscribed = false
        _state.update { current ->
            val updated = current.subscribedChannelIds.toMutableSet()
            nowSubscribed = updated.add(channelId)
            if (!nowSubscribed) updated.remove(channelId)
            current.copy(subscribedChannelIds = updated)
        }
        persistence?.let { p ->
            scope.launch { p.setSubscribed(resolvedChannel, nowSubscribed) }
        }
    }

    fun toggleLike(videoId: String, video: VideoItem? = null) {
        val resolved = video ?: MockCatalogData.videos.firstOrNull { it.id == videoId }
        var nowLiked = false
        _state.update { current ->
            val likes = current.likedVideoIds.toMutableSet()
            val dislikes = current.dislikedVideoIds.toMutableSet()
            nowLiked = likes.add(videoId)
            if (!nowLiked) {
                likes.remove(videoId)
            } else {
                dislikes.remove(videoId)
            }
            val updatedLikedList = when {
                nowLiked && resolved != null -> listOf(resolved) + current.likedVideos.filterNot { it.id == videoId }
                !nowLiked -> current.likedVideos.filterNot { it.id == videoId }
                else -> current.likedVideos
            }
            current.copy(
                likedVideoIds = likes,
                likedVideos = updatedLikedList,
                dislikedVideoIds = dislikes
            )
        }
        if (persistence != null && resolved != null) {
            scope.launch { persistence.setLiked(resolved, nowLiked) }
        }
    }

    fun toggleDislike(videoId: String, video: VideoItem? = null) {
        var removedLike = false
        _state.update { current ->
            val likes = current.likedVideoIds.toMutableSet()
            val dislikes = current.dislikedVideoIds.toMutableSet()
            if (!dislikes.add(videoId)) {
                dislikes.remove(videoId)
            } else {
                removedLike = likes.remove(videoId)
            }
            current.copy(
                likedVideoIds = likes,
                likedVideos = if (removedLike) current.likedVideos.filterNot { it.id == videoId } else current.likedVideos,
                dislikedVideoIds = dislikes
            )
        }
        if (removedLike && persistence != null) {
            val resolved = video ?: MockCatalogData.videos.firstOrNull { it.id == videoId }
            if (resolved != null) {
                scope.launch { persistence.setLiked(resolved, false) }
            }
        }
    }

    fun toggleWatchLater(video: VideoItem): Boolean {
        var added = false
        _state.update { current ->
            val existing = current.watchLaterVideos.any { it.id == video.id }
            val updated = if (existing) {
                added = false
                current.watchLaterVideos.filterNot { it.id == video.id }
            } else {
                added = true
                listOf(video) + current.watchLaterVideos
            }
            current.copy(watchLaterVideos = updated)
        }
        persistence?.let { p ->
            scope.launch { p.setWatchLater(video, added) }
        }
        return added
    }

    fun recordWatched(video: VideoItem) {
        _state.update { current ->
            val existingProgress = current.watchProgressByVideoId[video.id] ?: video.watchProgress
            val entry = video.copy(watchProgress = existingProgress)
            val updated = listOf(entry) + current.watchHistory.filterNot { it.id == video.id }
            current.copy(watchHistory = updated.take(40))
        }
        persistence?.let { p ->
            scope.launch { p.recordWatched(video) }
        }
    }

    fun updateWatchProgress(video: VideoItem, positionMs: Long, totalDurationMs: Long) {
        val safeDuration = if (totalDurationMs > 0L) totalDurationMs else video.durationMs
        val fraction = if (!video.isLive && safeDuration > 0L) {
            (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        _state.update { current ->
            current.copy(
                watchProgressByVideoId = current.watchProgressByVideoId + (video.id to fraction),
                lastPositionMsByVideoId = current.lastPositionMsByVideoId + (video.id to positionMs.coerceAtLeast(0L)),
                watchHistory = current.watchHistory.map {
                    if (it.id == video.id) it.copy(watchProgress = fraction, durationMs = safeDuration) else it
                }
            )
        }
        persistence?.let { p ->
            scope.launch { p.updateWatchProgress(video, positionMs, safeDuration) }
        }
    }

    fun getLastPlaybackPositionMs(videoId: String): Long {
        return _state.value.lastPositionMsByVideoId[videoId] ?: 0L
    }

    fun hideVideo(videoId: String) {
        _state.update { current ->
            current.copy(hiddenVideoIds = current.hiddenVideoIds + videoId)
        }
    }

    fun addSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        _state.update { current ->
            val updated = listOf(clean) + current.recentSearches.filterNot {
                it.equals(clean, ignoreCase = true)
            }
            current.copy(recentSearches = updated.take(12))
        }
        persistence?.let { p ->
            scope.launch { p.addSearchQuery(clean) }
        }
    }

    fun removeSearchQuery(query: String) {
        _state.update { current ->
            current.copy(recentSearches = current.recentSearches.filterNot { it == query })
        }
        persistence?.let { p ->
            scope.launch { p.removeSearchQuery(query) }
        }
    }
}
