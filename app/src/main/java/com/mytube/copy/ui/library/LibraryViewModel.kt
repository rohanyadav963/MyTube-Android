package com.mytube.copy.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.state.UserLibraryStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class LibraryUiState(
    val watchHistory: List<VideoItem> = emptyList(),
    val likedVideos: List<VideoItem> = emptyList(),
    val watchLaterVideos: List<VideoItem> = emptyList(),
    val subscribedCount: Int = 0
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    val libraryStore: UserLibraryStore
) : ViewModel() {

    val uiState: StateFlow<LibraryUiState> = libraryStore.state
        .map { library ->
            LibraryUiState(
                watchHistory = library.watchHistory,
                likedVideos = library.likedVideos.map { video ->
                    val progress = library.watchProgressByVideoId[video.id]
                    if (progress != null) video.copy(watchProgress = progress) else video
                },
                watchLaterVideos = library.watchLaterVideos.map { video ->
                    val progress = library.watchProgressByVideoId[video.id]
                    if (progress != null) video.copy(watchProgress = progress) else video
                },
                subscribedCount = library.subscribedChannelIds.size
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryUiState()
        )
}
