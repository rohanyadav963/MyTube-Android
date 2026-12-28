package com.mytube.copy.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import com.mytube.copy.ui.state.UserLibraryStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val watchHistory: List<VideoItem> = emptyList(),
    val likedVideos: List<VideoItem> = emptyList(),
    val watchLaterVideos: List<VideoItem> = emptyList(),
    val subscribedCount: Int = 0
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: YouTubeRepository,
    val libraryStore: UserLibraryStore
) : ViewModel() {

    private val catalog = MutableStateFlow<List<VideoItem>>(emptyList())

    val uiState: StateFlow<LibraryUiState> = combine(
        catalog,
        libraryStore.state
    ) { allVideos, library ->
        val liked = allVideos.filter { it.id in library.likedVideoIds }
        val fallbackHistory = if (library.watchHistory.isEmpty()) {
            allVideos.filter { it.watchProgress > 0.05f }
        } else {
            library.watchHistory
        }
        LibraryUiState(
            watchHistory = fallbackHistory,
            likedVideos = liked,
            watchLaterVideos = library.watchLaterVideos,
            subscribedCount = library.subscribedChannelIds.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            catalog.value = repository.getHomeFeed(FeedCategory.ALL)
        }
    }
}
