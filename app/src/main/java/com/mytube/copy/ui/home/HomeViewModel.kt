package com.mytube.copy.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import com.mytube.copy.ui.state.UserLibraryStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: YouTubeRepository,
    val libraryStore: UserLibraryStore
) : ViewModel() {

    private val selectedCategory = MutableStateFlow(FeedCategory.ALL)
    private val isRefreshing = MutableStateFlow(false)
    private val hasLoadedOnce = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)

    private val cachedVideos = selectedCategory.flatMapLatest { category ->
        repository.observeHomeFeed(category)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        selectedCategory,
        cachedVideos,
        libraryStore.state,
        isRefreshing,
        combine(hasLoadedOnce, errorMessage) { loaded, err -> loaded to err }
    ) { category, videos, library, refreshing, (loaded, error) ->
        val hydrated = videos
            .filterNot { it.id in library.hiddenVideoIds }
            .map { video ->
                val persistedProgress = library.watchProgressByVideoId[video.id]
                if (persistedProgress != null) video.copy(watchProgress = persistedProgress) else video
            }
        HomeUiState(
            selectedCategory = category,
            videos = hydrated,
            // Show shimmer ONLY when Room cache is empty and initial fetch hasn't finished yet.
            isLoading = hydrated.isEmpty() && !loaded,
            isRefreshing = refreshing,
            errorMessage = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    val libraryState = libraryStore.state

    init {
        refreshInBackground(FeedCategory.ALL, userTriggered = false)
    }

    fun selectCategory(category: String) {
        if (category == selectedCategory.value) return
        selectedCategory.value = category
        hasLoadedOnce.value = false
        refreshInBackground(category, userTriggered = false)
    }

    fun refresh() {
        refreshInBackground(selectedCategory.value, userTriggered = true)
    }

    fun toggleWatchLater(video: VideoItem): Boolean {
        return libraryStore.toggleWatchLater(video)
    }

    fun markNotInterested(videoId: String) {
        libraryStore.hideVideo(videoId)
    }

    private fun refreshInBackground(category: String, userTriggered: Boolean) {
        viewModelScope.launch {
            if (userTriggered) isRefreshing.value = true
            errorMessage.update { null }
            try {
                repository.refreshHomeFeed(category)
            } catch (t: Throwable) {
                errorMessage.value = t.message ?: "Unable to refresh feed"
            } finally {
                hasLoadedOnce.value = true
                if (userTriggered) isRefreshing.value = false
            }
        }
    }
}
