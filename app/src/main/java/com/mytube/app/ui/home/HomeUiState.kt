package com.mytube.app.ui.home

import com.mytube.app.domain.model.FeedCategory
import com.mytube.app.domain.model.VideoItem

data class HomeUiState(
    val categories: List<String> = FeedCategory.homeCategories,
    val selectedCategory: String = FeedCategory.ALL,
    val videos: List<VideoItem> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null
)
