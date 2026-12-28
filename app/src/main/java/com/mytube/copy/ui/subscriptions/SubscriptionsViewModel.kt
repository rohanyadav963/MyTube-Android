package com.mytube.copy.ui.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.domain.model.ChannelItem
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SubscriptionsUiState(
    val subscribedChannels: List<ChannelItem> = emptyList(),
    val selectedChannelId: String? = null,
    val videos: List<VideoItem> = emptyList(),
    val isLoading: Boolean = true
)

@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    private val repository: YouTubeRepository,
    val libraryStore: UserLibraryStore
) : ViewModel() {

    private val allChannels = MutableStateFlow<List<ChannelItem>>(emptyList())
    private val selectedChannelId = MutableStateFlow<String?>(null)
    private val isLoading = MutableStateFlow(true)

    val uiState: StateFlow<SubscriptionsUiState> = combine(
        repository.observeHomeFeed(FeedCategory.ALL),
        allChannels,
        selectedChannelId,
        libraryStore.state,
        isLoading
    ) { videos, channels, selectedId, library, loading ->
        val subscribed = channels.filter { it.id in library.subscribedChannelIds }
        val filteredVideos = videos
            .filter { it.channelId in library.subscribedChannelIds }
            .filter { it.id !in library.hiddenVideoIds }
            .filter { selectedId == null || it.channelId == selectedId }
            .sortedByDescending { it.publishedTimestamp }
            .map { video ->
                val progress = library.watchProgressByVideoId[video.id]
                if (progress != null) video.copy(watchProgress = progress) else video
            }

        SubscriptionsUiState(
            subscribedChannels = subscribed,
            selectedChannelId = if (subscribed.any { it.id == selectedId }) selectedId else null,
            videos = filteredVideos,
            isLoading = loading && filteredVideos.isEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SubscriptionsUiState()
    )

    val libraryState = libraryStore.state

    init {
        loadData()
    }

    fun selectChannel(channelId: String?) {
        selectedChannelId.update { current -> if (current == channelId) null else channelId }
    }

    fun toggleWatchLater(video: VideoItem): Boolean = libraryStore.toggleWatchLater(video)

    fun markNotInterested(videoId: String) = libraryStore.hideVideo(videoId)

    private fun loadData() {
        viewModelScope.launch {
            isLoading.value = true
            try {
                allChannels.value = repository.getChannels()
                repository.refreshHomeFeed(FeedCategory.ALL)
            } finally {
                isLoading.value = false
            }
        }
    }
}
