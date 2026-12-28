package com.mytube.copy.data.local.mapper

import com.mytube.copy.data.local.entity.CachedVideoEntity
import com.mytube.copy.data.local.entity.SavedPlaylistEntity
import com.mytube.copy.data.local.entity.SubscribedChannelEntity
import com.mytube.copy.data.local.entity.WatchHistoryEntity
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.VideoItem

fun VideoItem.toCachedEntity(
    feedCategory: String,
    positionIndex: Int,
    cachedAtTimestamp: Long
): CachedVideoEntity = CachedVideoEntity(
    videoId = id,
    category = feedCategory,
    title = title,
    thumbnailUrl = thumbnailUrl,
    duration = duration,
    viewsText = viewsText,
    uploadedAt = uploadedAt,
    channelId = channelId,
    channelName = channelName,
    channelAvatarUrl = channelAvatarUrl,
    cachedAtTimestamp = cachedAtTimestamp,
    subscriberCount = subscriberCount,
    isLive = isLive,
    isShort = isShort,
    description = description,
    likeCount = likeCount,
    rawCategory = category,
    publishedTimestamp = publishedTimestamp,
    durationMs = durationMs,
    defaultWatchProgress = watchProgress,
    positionIndex = positionIndex
)

fun CachedVideoEntity.toDomain(): VideoItem = VideoItem(
    id = videoId,
    title = title,
    thumbnailUrl = thumbnailUrl,
    duration = duration,
    viewsText = viewsText,
    uploadedAt = uploadedAt,
    channelId = channelId,
    channelName = channelName,
    channelAvatarUrl = channelAvatarUrl,
    subscriberCount = subscriberCount,
    isLive = isLive,
    isShort = isShort,
    description = description,
    likeCount = likeCount,
    category = rawCategory,
    watchProgress = defaultWatchProgress,
    publishedTimestamp = publishedTimestamp,
    durationMs = durationMs
)

fun VideoItem.toWatchHistoryEntity(
    lastPlaybackPositionMs: Long,
    totalDurationMs: Long,
    watchedAtTimestamp: Long
): WatchHistoryEntity = WatchHistoryEntity(
    videoId = id,
    title = title,
    thumbnailUrl = thumbnailUrl,
    duration = duration,
    viewsText = viewsText,
    uploadedAt = uploadedAt,
    channelId = channelId,
    channelName = channelName,
    channelAvatarUrl = channelAvatarUrl,
    subscriberCount = subscriberCount,
    isLive = isLive,
    isShort = isShort,
    description = description,
    likeCount = likeCount,
    category = category,
    publishedTimestamp = publishedTimestamp,
    lastPlaybackPositionMs = lastPlaybackPositionMs.coerceAtLeast(0L),
    totalDurationMs = if (totalDurationMs > 0L) totalDurationMs else durationMs,
    watchedAtTimestamp = watchedAtTimestamp
)

fun WatchHistoryEntity.progressFraction(): Float =
    if (!isLive && totalDurationMs > 0L) {
        (lastPlaybackPositionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

fun WatchHistoryEntity.toDomain(): VideoItem = VideoItem(
    id = videoId,
    title = title,
    thumbnailUrl = thumbnailUrl,
    duration = duration,
    viewsText = viewsText,
    uploadedAt = uploadedAt,
    channelId = channelId,
    channelName = channelName,
    channelAvatarUrl = channelAvatarUrl,
    subscriberCount = subscriberCount,
    isLive = isLive,
    isShort = isShort,
    description = description,
    likeCount = likeCount,
    category = category,
    watchProgress = progressFraction(),
    publishedTimestamp = publishedTimestamp,
    durationMs = totalDurationMs
)

fun VideoItem.toSavedPlaylistEntity(
    playlistType: String,
    savedAtTimestamp: Long
): SavedPlaylistEntity = SavedPlaylistEntity(
    videoId = id,
    playlistType = playlistType,
    title = title,
    thumbnailUrl = thumbnailUrl,
    duration = duration,
    viewsText = viewsText,
    uploadedAt = uploadedAt,
    channelId = channelId,
    channelName = channelName,
    channelAvatarUrl = channelAvatarUrl,
    subscriberCount = subscriberCount,
    isLive = isLive,
    isShort = isShort,
    description = description,
    likeCount = likeCount,
    category = category,
    publishedTimestamp = publishedTimestamp,
    durationMs = durationMs,
    savedAtTimestamp = savedAtTimestamp
)

fun SavedPlaylistEntity.toDomain(): VideoItem = VideoItem(
    id = videoId,
    title = title,
    thumbnailUrl = thumbnailUrl,
    duration = duration,
    viewsText = viewsText,
    uploadedAt = uploadedAt,
    channelId = channelId,
    channelName = channelName,
    channelAvatarUrl = channelAvatarUrl,
    subscriberCount = subscriberCount,
    isLive = isLive,
    isShort = isShort,
    description = description,
    likeCount = likeCount,
    category = category,
    publishedTimestamp = publishedTimestamp,
    durationMs = durationMs
)

fun ChannelItem.toSubscribedEntity(subscribedAtTimestamp: Long): SubscribedChannelEntity =
    SubscribedChannelEntity(
        channelId = id,
        channelName = name,
        channelAvatarUrl = avatarUrl,
        subscriberCount = subscriberCount,
        handle = handle,
        hasNewUploads = hasNewUploads,
        subscribedAtTimestamp = subscribedAtTimestamp
    )
