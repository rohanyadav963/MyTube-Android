package com.mytube.copy.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.components.CompactHorizontalVideoCard
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    bottomContentPadding: Dp,
    isLoggedIn: Boolean,
    accountName: String?,
    accountAvatarUrl: String? = null,
    onAccountClick: () -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onSearchClick: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = YtBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "You",
                        style = MaterialTheme.typography.titleLarge,
                        color = YtTextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YtBackground),
                actions = {
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = YtTextPrimary
                        )
                    }
                    IconButton(onClick = onAccountClick) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = YtTextPrimary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = bottomContentPadding + 24.dp)
        ) {
            item(key = "profile_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAccountClick)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLoggedIn && !accountAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = accountAvatarUrl,
                            contentDescription = accountName ?: "Account",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(YtSurfaceElevated)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(YtAccentRed),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (accountName?.firstOrNull() ?: 'M').uppercase(),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = YtTextPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = if (isLoggedIn) (accountName ?: "MyTube Member") else "Sign in to MyTube",
                            style = MaterialTheme.typography.titleLarge,
                            color = YtTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isLoggedIn) {
                                "Session Active • ${uiState.subscribedCount} subscriptions"
                            } else {
                                "Tap to connect Google • ${uiState.subscribedCount} subscriptions"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isLoggedIn) {
                                androidx.compose.ui.graphics.Color(0xFF2ECC71)
                            } else {
                                YtTextSecondary
                            }
                        )
                    }
                }
                HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
            }

            // History section
            item(key = "history_section") {
                SectionHeader(
                    icon = Icons.Outlined.History,
                    title = "History",
                    countLabel = "${uiState.watchHistory.size} videos"
                )
                if (uiState.watchHistory.isEmpty()) {
                    EmptySectionHint("Videos you watch will appear here.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(uiState.watchHistory, key = { "hist_${it.id}" }) { video ->
                            CompactHorizontalVideoCard(
                                video = video,
                                onClick = { onVideoClick(video) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            // Watch Later playlist section
            item(key = "watch_later_section") {
                SectionHeader(
                    icon = Icons.Outlined.AccessTime,
                    title = "Watch Later",
                    countLabel = "${uiState.watchLaterVideos.size} videos"
                )
                if (uiState.watchLaterVideos.isEmpty()) {
                    EmptySectionHint("Tap Save on any video to queue it for later.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(uiState.watchLaterVideos, key = { "wl_${it.id}" }) { video ->
                            CompactHorizontalVideoCard(
                                video = video,
                                onClick = { onVideoClick(video) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }

            // Liked Videos section
            item(key = "liked_header") {
                SectionHeader(
                    icon = Icons.Outlined.ThumbUp,
                    title = "Liked Videos",
                    countLabel = "${uiState.likedVideos.size} videos"
                )
            }

            if (uiState.likedVideos.isEmpty()) {
                item(key = "liked_empty") {
                    EmptySectionHint("Videos you like will appear here.")
                }
            } else {
                items(uiState.likedVideos, key = { "liked_${it.id}" }) { video ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onVideoClick(video) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = video.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(136.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(YtSurfaceElevated)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = video.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = YtTextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${video.channelName} • ${video.viewsText}",
                                style = MaterialTheme.typography.bodySmall,
                                color = YtTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    countLabel: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = YtTextPrimary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = YtTextPrimary
            )
        }
        Text(
            text = countLabel,
            style = MaterialTheme.typography.bodySmall,
            color = YtTextSecondary
        )
    }
}

@Composable
private fun EmptySectionHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(YtSurfaceElevated.copy(alpha = 0.6f))
            .padding(16.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = YtTextSecondary
        )
    }
}
