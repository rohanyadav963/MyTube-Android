package com.mytube.copy.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NorthWest
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.ui.components.VideoCard
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtChipSelectedBg
import com.mytube.copy.ui.theme.YtChipSelectedText
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary
import com.mytube.copy.ui.util.FormatUtils

@Composable
fun SearchScreen(
    bottomContentPadding: Dp,
    onBackClick: () -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YtBackground)
            .statusBarsPadding()
    ) {
        // Search Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                keyboard?.hide()
                onBackClick()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = YtTextPrimary
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(YtSurfaceElevated)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (uiState.query.isEmpty()) {
                    Text(
                        text = "Search MyTube",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YtTextSecondary
                    )
                }
                BasicTextField(
                    value = uiState.query,
                    onValueChange = viewModel::onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = YtTextPrimary),
                    cursorBrush = SolidColor(YtTextPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboard?.hide()
                            viewModel.submitQuery()
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }

            if (uiState.query.isNotEmpty()) {
                IconButton(onClick = { viewModel.clearQuery() }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear search",
                        tint = YtTextPrimary
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(12.dp))
            }
        }

        if (uiState.isSearching) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = YtAccentRed,
                trackColor = YtSurfaceElevated
            )
        } else {
            HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
        }

        if (!uiState.hasSubmitted && uiState.query.isBlank()) {
            // Recent Search History
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp)
            ) {
                items(libraryState.recentSearches, key = { "recent_$it" }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                keyboard?.hide()
                                viewModel.submitQuery(item)
                            }
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = YtTextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(18.dp))
                        Text(
                            text = item,
                            style = MaterialTheme.typography.titleSmall,
                            color = YtTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.removeHistoryItem(item) }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Remove search",
                                tint = YtTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = { viewModel.onQueryChange(item) }) {
                            Icon(
                                imageVector = Icons.Outlined.NorthWest,
                                contentDescription = "Fill query",
                                tint = YtTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        } else {
            val resultsListState = androidx.compose.foundation.lazy.rememberLazyListState()
            val shouldLoadMore = remember {
                androidx.compose.runtime.derivedStateOf {
                    val total = resultsListState.layoutInfo.totalItemsCount
                    val lastVisible = resultsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    total > 4 && lastVisible >= total - 4
                }
            }
            LaunchedEffect(shouldLoadMore.value, uiState.results.size) {
                if (shouldLoadMore.value && uiState.results.isNotEmpty() && !uiState.isSearching && uiState.canLoadMore) {
                    viewModel.loadMore()
                }
            }

            LazyColumn(
                state = resultsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding + 24.dp)
            ) {
                if (uiState.matchingChannels.isNotEmpty()) {
                    items(uiState.matchingChannels, key = { "ch_${it.id}" }) { channel ->
                        val isSubscribed = channel.id in libraryState.subscribedChannelIds
                        SearchChannelRow(
                            channel = channel,
                            isSubscribed = isSubscribed,
                            onSubscribeToggle = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.toggleSubscribe(channel.id)
                            }
                        )
                        HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
                    }
                }

                if (uiState.results.isEmpty() && uiState.matchingChannels.isEmpty() && !uiState.isSearching) {
                    item(key = "no_results") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 64.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No results found",
                                style = MaterialTheme.typography.titleMedium,
                                color = YtTextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Try different keywords like Tech, Gaming, Music, Live, or Compose.",
                                style = MaterialTheme.typography.bodySmall,
                                color = YtTextSecondary
                            )
                        }
                    }
                } else {
                    items(
                        items = uiState.results.filterNot { it.id in libraryState.hiddenVideoIds },
                        key = { "res_${it.id}" }
                    ) { video ->
                        val isSaved = libraryState.watchLaterVideos.any { it.id == video.id }
                        val displayVideo = libraryState.watchProgressByVideoId[video.id]
                            ?.let { video.copy(watchProgress = it) } ?: video
                        VideoCard(
                            video = displayVideo,
                            isSavedToWatchLater = isSaved,
                            onClick = {
                                keyboard?.hide()
                                onVideoClick(video)
                            },
                            onToggleWatchLater = {
                                val added = viewModel.toggleWatchLater(video)
                                onShowMessage(
                                    if (added) "Saved to Watch Later" else "Removed from Watch Later"
                                )
                            },
                            onShare = { FormatUtils.shareVideo(context, video) },
                            onNotInterested = {
                                viewModel.markNotInterested(video.id)
                                onShowMessage("Video hidden")
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                    if (uiState.isLoadingMore) {
                        item(key = "search_load_more_spinner") {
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

@Composable
private fun SearchChannelRow(
    channel: ChannelItem,
    isSubscribed: Boolean,
    onSubscribeToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsyncImage(
            model = channel.avatarUrl,
            contentDescription = channel.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(YtSurfaceElevated)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                color = YtTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${channel.handle} • ${channel.subscriberCount}",
                style = MaterialTheme.typography.bodySmall,
                color = YtTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(if (isSubscribed) YtSurfaceElevated else YtChipSelectedBg)
                .clickable(onClick = onSubscribeToggle)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isSubscribed) "Subscribed" else "Subscribe",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isSubscribed) YtTextPrimary else YtChipSelectedText
            )
        }
    }
}
