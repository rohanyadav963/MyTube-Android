package com.mytube.app.ui.search

import com.mytube.app.domain.model.ChannelItem
import com.mytube.app.domain.model.VideoItem

data class SearchUiState(
    val query: String = "",
    val hasSubmitted: Boolean = false,
    val isSearching: Boolean = false,
    val matchingChannels: List<ChannelItem> = emptyList(),
    val results: List<VideoItem> = emptyList()
)
