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
    private val isLoadingMore = MutableStateFlow(false)
    private val canLoadMore = MutableStateFlow(true)
    private val hasLoadedOnce = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)

    private val cachedVideos = selectedCategory.flatMapLatest { category ->
        repository.observeHomeFeed(category)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        selectedCategory,
        cachedVideos,
        libraryStore.state,
        combine(isRefreshing, isLoadingMore, canLoadMore) { ref, more, can -> Triple(ref, more, can) },
        combine(hasLoadedOnce, errorMessage) { loaded, err -> loaded to err }
    ) { category, videos, library, (refreshing, loadingMore, moreAvailable), (loaded, error) ->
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
            isLoadingMore = loadingMore,
            canLoadMore = moreAvailable,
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
        canLoadMore.value = true
        refreshInBackground(category, userTriggered = false)
    }

    fun refresh() {
        canLoadMore.value = true
        refreshInBackground(selectedCategory.value, userTriggered = true)
    }

    fun loadMore() {
        if (isLoadingMore.value || isRefreshing.value || !canLoadMore.value) return
        val category = selectedCategory.value
        viewModelScope.launch {
            isLoadingMore.value = true
            try {
                val added = repository.loadMoreHomeFeed(category)
                if (added.isEmpty()) {
                    canLoadMore.value = false
                }
            } catch (_: Throwable) {
                canLoadMore.value = false
            } finally {
                isLoadingMore.value = false
            }
        }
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
