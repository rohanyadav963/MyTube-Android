package com.mytube.copy.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.components.CategoryChipsRow
import com.mytube.copy.ui.components.MyTubeLogo
import com.mytube.copy.ui.components.ShimmerVideoCard
import com.mytube.copy.ui.components.VideoCard
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary
import com.mytube.copy.ui.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    bottomContentPadding: Dp,
    isLoggedIn: Boolean,
    accountName: String? = null,
    accountAvatarUrl: String? = null,
    onAccountClick: () -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onSearchClick: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val pullState = rememberPullToRefreshState()
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.selectedCategory) {
        if (!uiState.isLoading) {
            listState.scrollToItem(0)
        }
    }

    // Trigger infinite scroll pagination when within 3 items of the bottom.
    val shouldLoadMore = remember {
        androidx.compose.runtime.derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 3 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMore.value, uiState.videos.size) {
        if (shouldLoadMore.value && uiState.videos.isNotEmpty() && !uiState.isLoading && uiState.canLoadMore) {
            viewModel.loadMore()
        }
    }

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
                            coil3.compose.AsyncImage(
                                model = accountAvatarUrl,
                                contentDescription = accountName ?: "Account",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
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
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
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
                                    .background(androidx.compose.ui.graphics.Color(0xFF2ECC71))
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            state = pullState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = uiState.isRefreshing,
                    containerColor = YtSurfaceElevated,
                    color = YtTextPrimary,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp)
            ) {
                stickyHeader(key = "category_chips") {
                    CategoryChipsRow(
                        categories = uiState.categories,
                        selectedCategory = uiState.selectedCategory,
                        onCategorySelected = viewModel::selectCategory
                    )
                }

                if (uiState.isLoading) {
                    items(4, key = { "shimmer_$it" }) {
                        ShimmerVideoCard()
                    }
                } else if (uiState.videos.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 64.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = uiState.errorMessage ?: "No videos in this category yet.",
                                style = MaterialTheme.typography.titleMedium,
                                color = YtTextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Check your connection and retry or pick another filter chip.",
                                style = MaterialTheme.typography.bodySmall,
                                color = YtTextSecondary
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            androidx.compose.material3.Button(
                                onClick = viewModel::refresh,
                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                    containerColor = YtSurfaceElevated,
                                    contentColor = YtTextPrimary
                                )
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                } else {
                    items(
                        items = uiState.videos,
                        key = { it.id }
                    ) { video ->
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
                    if (uiState.isLoadingMore) {
                        item(key = "home_load_more_spinner") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    color = YtAccentRed,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
