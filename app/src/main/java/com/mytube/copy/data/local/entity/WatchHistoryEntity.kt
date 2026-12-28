package com.mytube.copy.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watch_history",
    indices = [Index(value = ["watchedAtTimestamp"])]
)
data class WatchHistoryEntity(
    @PrimaryKey
    val videoId: String,
    val title: String,
    val thumbnailUrl: String,
    val duration: String,
    val viewsText: String,
    val uploadedAt: String,
    val channelId: String,
    val channelName: String,
    val channelAvatarUrl: String,
    val subscriberCount: String = "",
    val isLive: Boolean = false,
    val isShort: Boolean = false,
    val description: String = "",
    val likeCount: Long = 0L,
    val category: String = "Tech",
    val publishedTimestamp: Long = 0L,
    val lastPlaybackPositionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val watchedAtTimestamp: Long = 0L
)
