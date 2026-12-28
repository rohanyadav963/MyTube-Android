package com.mytube.copy.data.local.entity

import androidx.room.Entity
import androidx.room.Index

object PlaylistType {
    const val WATCH_LATER = "WATCH_LATER"
    const val LIKED = "LIKED"
}

@Entity(
    tableName = "saved_playlists",
    primaryKeys = ["videoId", "playlistType"],
    indices = [Index(value = ["playlistType", "savedAtTimestamp"])]
)
data class SavedPlaylistEntity(
    val videoId: String,
    val playlistType: String,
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
    val durationMs: Long = 0L,
    val savedAtTimestamp: Long = 0L
)
