package com.mytube.copy.domain.model

data class ChannelItem(
    val id: String,
    val name: String,
    val handle: String,
    val avatarUrl: String,
    val subscriberCount: String,
    val hasNewUploads: Boolean = false
)
