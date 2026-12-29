package com.mytube.copy.ui.watch

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.components.VideoCard
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtChipSelectedBg
import com.mytube.copy.ui.theme.YtChipSelectedText
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary
import com.mytube.copy.ui.util.FormatUtils

@Composable
fun WatchScreen(
    video: VideoItem,
    relatedVideos: List<VideoItem>,
    comments: List<CommentItem>,
    isSubscribed: Boolean,
    isLiked: Boolean,
    isDisliked: Boolean,
    isSavedToWatchLater: Boolean,
    watchLaterIds: Set<String>,
    playbackSpeed: Float,
    onSubscribeToggle: () -> Unit,
    onLikeToggle: () -> Unit,
    onDislikeToggle: () -> Unit,
    onSaveToggle: () -> Unit,
    onSpeedClick: () -> Unit,
    onPostComment: (String) -> Unit,
    onRelatedVideoClick: (VideoItem) -> Unit,
    onToggleRelatedWatchLater: (VideoItem) -> Unit,
    onHideVideo: (String) -> Unit,
    isLoadingMoreRelated: Boolean = false,
    canLoadMoreRelated: Boolean = true,
    onLoadMoreRelated: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var showDescriptionSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(video.id) {
        listState.scrollToItem(0)
    }

    val shouldLoadMoreRelated = remember {
        androidx.compose.runtime.derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 5 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMoreRelated.value, relatedVideos.size, video.id) {
        if (shouldLoadMoreRelated.value && relatedVideos.isNotEmpty() && canLoadMoreRelated && !isLoadingMoreRelated) {
            onLoadMoreRelated()
        }
    }

    val effectiveLikeCount = video.likeCount + if (isLiked) 1L else 0L

    if (showDescriptionSheet) {
        DescriptionBottomSheet(
            video = video,
            likeCount = effectiveLikeCount,
            onDismiss = { showDescriptionSheet = false }
        )
    }

    if (showCommentsSheet) {
        CommentsBottomSheet(
            comments = comments,
            onPostComment = onPostComment,
            onDismiss = { showCommentsSheet = false }
        )
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(YtBackground),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item(key = "video_info_${video.id}") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDescriptionSheet = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = YtTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (video.isLive) {
                            "${video.viewsText} • Live now"
                        } else {
                            "${video.viewsText} • ${video.uploadedAt}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "...more",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = YtTextPrimary
                    )
                }
            }
        }

        // Channel Action Row
        item(key = "channel_row_${video.id}") {
            val subBg by animateColorAsState(
                targetValue = if (isSubscribed) YtSurfaceElevated else YtChipSelectedBg,
                animationSpec = tween(200),
                label = "subBg"
            )
            val subText by animateColorAsState(
                targetValue = if (isSubscribed) YtTextPrimary else YtChipSelectedText,
                animationSpec = tween(200),
                label = "subText"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = video.channelAvatarUrl,
                    contentDescription = video.channelName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(YtSurfaceElevated)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.channelName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = YtTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = video.subscriberCount,
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(subBg)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSubscribeToggle()
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isSubscribed) "Subscribed" else "Subscribe",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = subText
                    )
                }
            }
        }

        // Horizontal Action Pills
        item(key = "actions_row_${video.id}") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Segmented Like / Dislike Pill
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(YtSurfaceElevated),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onLikeToggle()
                            }
                            .padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = "Like",
                            tint = YtTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = FormatUtils.formatCount(effectiveLikeCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = YtTextPrimary
                        )
                    }
                    VerticalDivider(
                        modifier = Modifier.height(20.dp),
                        thickness = 0.75.dp,
                        color = YtDivider
                    )
                    Box(
                        modifier = Modifier
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDislikeToggle()
                            }
                            .padding(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                            contentDescription = "Dislike",
                            tint = YtTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                ActionPill(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    onClick = { FormatUtils.shareVideo(context, video) }
                )

                ActionPill(
                    icon = if (isSavedToWatchLater) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    label = if (isSavedToWatchLater) "Saved" else "Save",
                    onClick = onSaveToggle
                )

                ActionPill(
                    icon = Icons.Outlined.Speed,
                    label = "${formatSpeed(playbackSpeed)}x",
                    onClick = onSpeedClick
                )
            }
        }

        // Comments Preview Card
        item(key = "comments_preview_${video.id}") {
            val topComment = comments.firstOrNull()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(YtSurfaceElevated)
                    .clickable { showCommentsSheet = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Comments",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = YtTextPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = comments.size.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary
                    )
                }
                if (topComment != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = topComment.authorAvatarUrl,
                            contentDescription = topComment.authorName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(YtBackground)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = topComment.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = YtTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap to view or add a comment",
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Up Next Header
        item(key = "up_next_header") {
            Text(
                text = "Up next",
                style = MaterialTheme.typography.titleMedium,
                color = YtTextPrimary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        items(relatedVideos, key = { "rel_${it.id}" }) { related ->
            VideoCard(
                video = related,
                isSavedToWatchLater = related.id in watchLaterIds,
                onClick = { onRelatedVideoClick(related) },
                onToggleWatchLater = { onToggleRelatedWatchLater(related) },
                onShare = { FormatUtils.shareVideo(context, related) },
                onNotInterested = { onHideVideo(related.id) },
                modifier = Modifier.animateItem()
            )
        }

        if (isLoadingMoreRelated) {
            item(key = "related_load_more_spinner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = com.mytube.copy.ui.theme.YtAccentRed,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(YtSurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = YtTextPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = YtTextPrimary
        )
    }
}

private fun formatSpeed(speed: Float): String {
    return if (speed % 1f == 0f) {
        "${speed.toInt()}.0"
    } else {
        speed.toString()
    }
}
