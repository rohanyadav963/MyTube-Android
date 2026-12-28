package com.mytube.copy.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "subscribed_channels")
data class SubscribedChannelEntity(
    @PrimaryKey
    val channelId: String,
    val channelName: String,
    val channelAvatarUrl: String,
    val subscriberCount: String,
    val handle: String = "",
    val hasNewUploads: Boolean = false,
    val subscribedAtTimestamp: Long = 0L
)
