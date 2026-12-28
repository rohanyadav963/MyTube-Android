package com.mytube.copy.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "cached_videos",
    primaryKeys = ["videoId", "category"],
    indices = [Index(value = ["category", "positionIndex"])]
)
data class CachedVideoEntity(
    val videoId: String,
    val category: String,
    val title: String,
    val thumbnailUrl: String,
    val duration: String,
    val viewsText: String,
    val uploadedAt: String,
    val channelId: String,
    val channelName: String,
    val channelAvatarUrl: String,
    val cachedAtTimestamp: Long,
    val subscriberCount: String = "",
    val isLive: Boolean = false,
    val isShort: Boolean = false,
    val description: String = "",
    val likeCount: Long = 0L,
    val rawCategory: String = "Tech",
    val publishedTimestamp: Long = 0L,
    val durationMs: Long = 0L,
    val defaultWatchProgress: Float = 0f,
    val positionIndex: Int = 0
)
