package com.mytube.copy.domain.model

data class StreamData(
    val videoId: String,
    val videoUrl: String,
    val audioUrl: String? = null,
    val fallbackMuxedUrl: String? = null,
    val qualities: List<String> = listOf("Auto", "1080p", "720p", "480p"),
    val captionsAvailable: Boolean = false,
    val requestHeaders: Map<String, String> = emptyMap(),
    val relatedVideos: List<VideoItem> = emptyList(),
    val comments: List<CommentItem> = emptyList(),
    val channelAvatarUrl: String = "",
    val subscriberCount: String = "",
    val useIFrameFallback: Boolean = false
)
