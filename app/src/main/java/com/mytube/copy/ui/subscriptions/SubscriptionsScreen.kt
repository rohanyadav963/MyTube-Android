package com.mytube.copy.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.components.MyTubeLogo
import com.mytube.copy.ui.components.ShimmerVideoCard
import com.mytube.copy.ui.components.VideoCard
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary
import com.mytube.copy.ui.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    bottomContentPadding: Dp,
    isLoggedIn: Boolean,
    accountName: String? = null,
    accountAvatarUrl: String? = null,
    onAccountClick: () -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onSearchClick: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: SubscriptionsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = YtBackground,
        topBar = {
            TopAppBar(
                title = { MyTubeLogo() },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = YtBackground,
                    scrolledContainerColor = YtBackground
                ),
                actions = {
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = YtTextPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(end = 12.dp, start = 4.dp)
                            .size(32.dp)
                            .clickable(onClick = onAccountClick),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoggedIn && !accountAvatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = accountAvatarUrl,
                                contentDescription = accountName ?: "Account",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(YtSurfaceElevated)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(YtAccentRed),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (accountName?.firstOrNull() ?: 'M').uppercase(),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = YtTextPrimary
                                )
                            }
                        }
                        if (isLoggedIn) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(YtBackground)
                                    .padding(1.5.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2ECC71))
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp)
        ) {
            item(key = "channel_strip") {
                if (uiState.subscribedChannels.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(uiState.subscribedChannels, key = { it.id }) { channel ->
                            val isSelected = uiState.selectedChannelId == channel.id
                            Column(
                                modifier = Modifier
                                    .width(64.dp)
                                    .clickable { viewModel.selectChannel(channel.id) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(modifier = Modifier.size(56.dp)) {
                                    AsyncImage(
                                        model = channel.avatarUrl,
                                        contentDescription = channel.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .align(Alignment.Center)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (isSelected) 2.dp else 0.dp,
                                                color = if (isSelected) YtTextPrimary else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .background(YtSurfaceElevated)
                                    )
                                    if (channel.hasNewUploads) {
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .align(Alignment.BottomEnd)
                                                .clip(CircleShape)
                                                .background(YtBackground)
                                                .padding(2.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF3EA6FF))
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = channel.name.substringBefore(" "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) YtTextPrimary else YtTextSecondary,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            if (uiState.isLoading) {
                items(3, key = { "sub_shimmer_$it" }) {
                    ShimmerVideoCard()
                }
            } else if (uiState.videos.isEmpty()) {
                item(key = "sub_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 72.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No videos from subscriptions",
                            style = MaterialTheme.typography.titleMedium,
                            color = YtTextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Subscribe to channels on any watch page to see their latest uploads here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = YtTextSecondary
                        )
                    }
                }
            } else {
                items(uiState.videos, key = { it.id }) { video ->
                    val isSaved = libraryState.watchLaterVideos.any { it.id == video.id }
                    VideoCard(
                        video = video,
                        isSavedToWatchLater = isSaved,
                        onClick = { onVideoClick(video) },
                        onToggleWatchLater = {
                            val added = viewModel.toggleWatchLater(video)
                            onShowMessage(
                                if (added) "Saved to Watch Later" else "Removed from Watch Later"
                            )
                        },
                        onShare = { FormatUtils.shareVideo(context, video) },
                        onNotInterested = {
                            viewModel.markNotInterested(video.id)
                            onShowMessage("Video hidden from feed")
                        },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}
