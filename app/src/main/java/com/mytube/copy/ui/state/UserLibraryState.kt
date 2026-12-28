package com.mytube.copy.ui.state

import com.mytube.copy.domain.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared in-memory reactive state backing Subscriptions, Watch History, Liked Videos,
 * Disliked Videos, Watch Later, Not Interested dismissals, and Search History for Phase 1.
 */
data class UserLibrarySnapshot(
    val subscribedChannelIds: Set<String> = setOf(
        "ch_android_lab",
        "ch_silicon_daily",
        "ch_pixel_quest",
        "ch_midnight_vinyl",
        "ch_deep_stack"
    ),
    val likedVideoIds: Set<String> = setOf("vid_01", "vid_06"),
    val dislikedVideoIds: Set<String> = emptySet(),
    val watchLaterVideos: List<VideoItem> = emptyList(),
    val watchHistory: List<VideoItem> = emptyList(),
    val hiddenVideoIds: Set<String> = emptySet(),
    val recentSearches: List<String> = listOf(
        "Jetpack Compose Media3",
        "Snapdragon 8 Elite",
        "lofi hip hop radio",
        "Elden Ring level 1",
        "Kotlin Coroutines"
    )
)

@Singleton
class UserLibraryStore @Inject constructor() {

    private val _state = MutableStateFlow(UserLibrarySnapshot())
    val state: StateFlow<UserLibrarySnapshot> = _state.asStateFlow()

    fun toggleSubscription(channelId: String) {
        _state.update { current ->
            val updated = current.subscribedChannelIds.toMutableSet()
            if (!updated.add(channelId)) updated.remove(channelId)
            current.copy(subscribedChannelIds = updated)
        }
    }

    fun toggleLike(videoId: String) {
        _state.update { current ->
            val likes = current.likedVideoIds.toMutableSet()
            val dislikes = current.dislikedVideoIds.toMutableSet()
            if (!likes.add(videoId)) {
                likes.remove(videoId)
            } else {
                dislikes.remove(videoId)
            }
            current.copy(likedVideoIds = likes, dislikedVideoIds = dislikes)
        }
    }

    fun toggleDislike(videoId: String) {
        _state.update { current ->
            val likes = current.likedVideoIds.toMutableSet()
            val dislikes = current.dislikedVideoIds.toMutableSet()
            if (!dislikes.add(videoId)) {
                dislikes.remove(videoId)
            } else {
                likes.remove(videoId)
            }
            current.copy(likedVideoIds = likes, dislikedVideoIds = dislikes)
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
        return added
    }

    fun recordWatched(video: VideoItem) {
        _state.update { current ->
            val updated = listOf(video) + current.watchHistory.filterNot { it.id == video.id }
            current.copy(watchHistory = updated.take(30))
        }
    }

    fun updateWatchProgress(videoId: String, progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        _state.update { current ->
            current.copy(
                watchHistory = current.watchHistory.map {
                    if (it.id == videoId) it.copy(watchProgress = clamped) else it
                }
            )
        }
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
            current.copy(recentSearches = updated.take(10))
        }
    }

    fun removeSearchQuery(query: String) {
        _state.update { current ->
            current.copy(recentSearches = current.recentSearches.filterNot { it == query })
        }
    }
}
