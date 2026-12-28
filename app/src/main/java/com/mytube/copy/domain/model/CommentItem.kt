package com.mytube.copy.domain.model

data class CommentItem(
    val id: String,
    val authorName: String,
    val authorAvatarUrl: String,
    val text: String,
    val timeAgo: String,
    val likeCount: Int,
    val replyCount: Int
)
