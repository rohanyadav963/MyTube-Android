package com.mytube.copy.domain.repository

import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem

interface YouTubeRepository {
    suspend fun getHomeFeed(category: String): List<VideoItem>
    suspend fun searchVideos(query: String): List<VideoItem>
    suspend fun getRelatedVideos(videoId: String): List<VideoItem>
    suspend fun getComments(videoId: String): List<CommentItem>
    suspend fun getStreamData(videoId: String): StreamData
    suspend fun getChannels(): List<ChannelItem> = emptyList()
}
