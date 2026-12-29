package com.mytube.copy.domain.repository

import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

interface YouTubeRepository {
    fun observeHomeFeed(category: String): Flow<List<VideoItem>> = flow {
        emit(getHomeFeed(category))
    }

    suspend fun refreshHomeFeed(category: String) {
        getHomeFeed(category)
    }

    suspend fun getHomeFeed(category: String): List<VideoItem>
    suspend fun loadMoreHomeFeed(category: String = com.mytube.copy.domain.model.FeedCategory.ALL): List<VideoItem> = emptyList()
    suspend fun searchVideos(query: String): List<VideoItem>
    suspend fun loadMoreSearchResults(query: String = ""): List<VideoItem> = emptyList()
    suspend fun clearHomeCache() {}
    suspend fun getRelatedVideos(videoId: String): List<VideoItem>
    suspend fun loadMoreRelatedVideos(videoId: String): List<VideoItem> = emptyList()
    suspend fun getComments(videoId: String): List<CommentItem>
    suspend fun getStreamData(videoId: String): StreamData
    suspend fun getChannels(): List<ChannelItem> = emptyList()
    fun resetConnectionPool() {}
}
