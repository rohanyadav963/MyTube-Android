package com.mytube.copy.ui.home

import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.VideoItem

data class HomeUiState(
    val categories: List<String> = FeedCategory.homeCategories,
    val selectedCategory: String = FeedCategory.ALL,
    val videos: List<VideoItem> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = true,
    val errorMessage: String? = null
)
