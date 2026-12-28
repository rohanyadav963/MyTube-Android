package com.mytube.app.domain.repository

import com.mytube.app.domain.model.ChannelItem
import com.mytube.app.domain.model.CommentItem
import com.mytube.app.domain.model.StreamData
import com.mytube.app.domain.model.VideoItem

interface YouTubeRepository {
    suspend fun getHomeFeed(category: String): List<VideoItem>
    suspend fun searchVideos(query: String): List<VideoItem>
    suspend fun getRelatedVideos(videoId: String): List<VideoItem>
    suspend fun getComments(videoId: String): List<CommentItem>
    suspend fun getStreamData(videoId: String): StreamData
    suspend fun getChannels(): List<ChannelItem> = emptyList()
}
