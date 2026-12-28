package com.mytube.copy.domain.model

data class VideoItem(
    val id: String,
    val title: String,
    val thumbnailUrl: String,
    val duration: String,
    val viewsText: String,
    val uploadedAt: String,
    val channelId: String,
    val channelName: String,
    val channelAvatarUrl: String,
    val subscriberCount: String,
    val isLive: Boolean,
    val isShort: Boolean,
    val description: String,
    val likeCount: Long,
    val category: String = "Tech",
    val watchProgress: Float = 0f,
    val publishedTimestamp: Long = 0L,
    val durationMs: Long = 0L
)
