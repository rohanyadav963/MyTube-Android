package com.mytube.copy.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import com.mytube.copy.ui.state.UserLibraryStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: YouTubeRepository,
    val libraryStore: UserLibraryStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val libraryState = libraryStore.state
    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update {
                it.copy(
                    hasSubmitted = false,
                    isSearching = false,
                    matchingChannels = emptyList(),
                    results = emptyList()
                )
            }
            return
        }
        searchJob = viewModelScope.launch {
            delay(200)
            executeSearch(query, recordHistory = false)
        }
    }

    fun submitQuery(query: String = _uiState.value.query) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        searchJob?.cancel()
        libraryStore.addSearchQuery(clean)
        _uiState.update { it.copy(query = clean) }
        searchJob = viewModelScope.launch {
            executeSearch(clean, recordHistory = true)
        }
    }

    fun clearQuery() {
        searchJob?.cancel()
        _uiState.value = SearchUiState()
    }

    fun removeHistoryItem(query: String) {
        libraryStore.removeSearchQuery(query)
    }

    fun toggleSubscribe(channelId: String) {
        val channel = _uiState.value.matchingChannels.firstOrNull { it.id == channelId }
        libraryStore.toggleSubscription(channelId, channel)
    }

    fun toggleWatchLater(video: VideoItem): Boolean = libraryStore.toggleWatchLater(video)

    fun markNotInterested(videoId: String) = libraryStore.hideVideo(videoId)

    fun loadMore() {
        val state = _uiState.value
        val clean = state.query.trim()
        if (clean.isEmpty() || !state.hasSubmitted || state.isSearching || state.isLoadingMore || !state.canLoadMore) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            try {
                val existingIds = _uiState.value.results.mapTo(HashSet()) { it.id }
                val added = repository.loadMoreSearchResults(clean).filterNot { it.id in existingIds }
                _uiState.update { current ->
                    if (current.query.trim() != clean) current
                    else current.copy(
                        isLoadingMore = false,
                        canLoadMore = added.isNotEmpty(),
                        results = current.results + added
                    )
                }
            } catch (_: Throwable) {
                _uiState.update { it.copy(isLoadingMore = false, canLoadMore = false) }
            }
        }
    }

    private suspend fun executeSearch(query: String, recordHistory: Boolean) {
        _uiState.update { it.copy(isSearching = true, isLoadingMore = false, canLoadMore = true, hasSubmitted = true) }
        val videos = repository.searchVideos(query)
        val channels = repository.getChannels().filter {
            it.name.contains(query, ignoreCase = true) ||
                it.handle.contains(query, ignoreCase = true)
        }
        if (recordHistory) {
            libraryStore.addSearchQuery(query)
        }
        _uiState.update {
            it.copy(
                isSearching = false,
                canLoadMore = videos.isNotEmpty(),
                results = videos,
                matchingChannels = channels
            )
        }
    }
}
