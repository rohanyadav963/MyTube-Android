package com.mytube.copy.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import com.mytube.copy.ui.state.UserLibraryStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: YouTubeRepository,
    val libraryStore: UserLibraryStore
) : ViewModel() {

    private val _rawState = MutableStateFlow(HomeUiState())

    val uiState: StateFlow<HomeUiState> = combine(
        _rawState,
        libraryStore.state
    ) { raw, library ->
        raw.copy(
            videos = raw.videos.filterNot { it.id in library.hiddenVideoIds }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    val libraryState = libraryStore.state

    init {
        loadCategory(_rawState.value.selectedCategory, isRefresh = false)
    }

    fun selectCategory(category: String) {
        if (category == _rawState.value.selectedCategory && _rawState.value.videos.isNotEmpty()) {
            return
        }
        _rawState.update { it.copy(selectedCategory = category) }
        loadCategory(category, isRefresh = false)
    }

    fun refresh() {
        loadCategory(_rawState.value.selectedCategory, isRefresh = true)
    }

    fun toggleWatchLater(video: VideoItem): Boolean {
        return libraryStore.toggleWatchLater(video)
    }

    fun markNotInterested(videoId: String) {
        libraryStore.hideVideo(videoId)
    }

    private fun loadCategory(category: String, isRefresh: Boolean) {
        viewModelScope.launch {
            _rawState.update {
                it.copy(
                    isLoading = !isRefresh,
                    isRefreshing = isRefresh,
                    errorMessage = null
                )
            }
            try {
                val items = repository.getHomeFeed(category)
                _rawState.update {
                    it.copy(
                        videos = items,
                        isLoading = false,
                        isRefreshing = false
                    )
                }
            } catch (t: Throwable) {
                _rawState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = t.message ?: "Unable to load feed"
                    )
                }
            }
        }
    }
}
