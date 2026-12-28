package com.mytube.copy.ui.search

import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.VideoItem

data class SearchUiState(
    val query: String = "",
    val hasSubmitted: Boolean = false,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = true,
    val matchingChannels: List<ChannelItem> = emptyList(),
    val results: List<VideoItem> = emptyList()
)
