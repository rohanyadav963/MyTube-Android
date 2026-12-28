package com.mytube.copy.ui.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mytube.copy.data.local.preferences.UserPreferences
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtChipSelectedBg
import com.mytube.copy.ui.theme.YtChipSelectedText
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurface
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SessionGreen = Color(0xFF2ECC71)
private val ShieldOrange = Color(0xFFFF6D00)
private val qualityOptions = listOf("Auto", "1080p", "720p", "480p")
private val speedOptions = listOf(1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountBottomSheet(
    preferences: UserPreferences,
    isUpdatingFilters: Boolean,
    cacheSizeBytes: Long = 0L,
    isClearingCache: Boolean = false,
    onSignInClick: () -> Unit,
    onRefreshSessionClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onToggleAdBlock: (Boolean) -> Unit,
    onUpdateFiltersClick: () -> Unit,
    onClearCacheClick: () -> Unit = {},
    onSelectQuality: (String) -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = YtSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Account & Settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = YtTextPrimary
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = YtTextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!preferences.isLoggedIn) {
                // Signed-out Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(YtSurfaceElevated)
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(YtBackgroundTint()),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            tint = YtTextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Guest User • Sign in to MyTube",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = YtTextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Connect your Google account to sync personal recommendations, subscriptions, and watch history across sessions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onSignInClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YtChipSelectedBg,
                            contentColor = YtChipSelectedText
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Sign in with Google",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            } else {
                // Signed-in Active Session Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(YtSurfaceElevated)
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!preferences.accountAvatarUrl.isNullOrBlank()) {
                            coil3.compose.AsyncImage(
                                model = preferences.accountAvatarUrl,
                                contentDescription = preferences.accountName ?: "Account",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(YtBackgroundTint())
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(YtAccentRed),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (preferences.accountName?.firstOrNull() ?: 'M').uppercase(),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = YtTextPrimary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preferences.accountName ?: "MyTube Member",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = YtTextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SessionGreen.copy(alpha = 0.16f))
                                    .border(0.75.dp, SessionGreen.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = SessionGreen,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Signed In (Session Active)",
                                    color = SessionGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRefreshSessionClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YtBackgroundTint(),
                                contentColor = YtTextPrimary
                            ),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Refresh Session", maxLines = 1, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = onSignOutClick,
                            border = BorderStroke(
                                width = 1.dp,
                                brush = SolidColor(YtAccentRed.copy(alpha = 0.7f))
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = YtAccentRed),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out", maxLines = 1, fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Brave-style MyTube Shields (Ad-Blocker) Card
            MyTubeShieldsCard(
                preferences = preferences,
                isUpdatingFilters = isUpdatingFilters,
                onToggleAdBlock = onToggleAdBlock,
                onUpdateFiltersClick = onUpdateFiltersClick
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Automatic Storage & Temp Cache Hygiene Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(YtSurfaceElevated)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cache: ${com.mytube.copy.data.cache.CacheCleanupManager.formatBytes(cacheSizeBytes)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = YtTextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Auto-capped (80 MB images • 100 MB media). Keeps you signed in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                OutlinedButton(
                    onClick = onClearCacheClick,
                    enabled = !isClearingCache,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, SolidColor(YtDivider)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = YtTextPrimary)
                ) {
                    if (isClearingCache) {
                        CircularProgressIndicator(
                            color = YtAccentRed,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text("Clear Cache", maxLines = 1, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Playback Preferences",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = YtTextPrimary
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.HighQuality,
                    contentDescription = null,
                    tint = YtTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Default quality",
                    style = MaterialTheme.typography.bodySmall,
                    color = YtTextSecondary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                qualityOptions.forEach { quality ->
                    SelectableChip(
                        label = quality,
                        selected = preferences.defaultPlaybackQuality == quality,
                        onClick = { onSelectQuality(quality) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Speed,
                    contentDescription = null,
                    tint = YtTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Default speed",
                    style = MaterialTheme.typography.bodySmall,
                    color = YtTextSecondary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                speedOptions.forEach { speed ->
                    SelectableChip(
                        label = if (speed == 1.0f) "1.0x" else "${speed}x",
                        selected = preferences.defaultPlaybackSpeed == speed,
                        onClick = { onSelectSpeed(speed) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Autoplay next video",
                        style = MaterialTheme.typography.bodyMedium,
                        color = YtTextPrimary
                    )
                    Text(
                        text = "Saved locally in Jetpack DataStore",
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary
                    )
                }
                Switch(
                    checked = preferences.autoplayEnabled,
                    onCheckedChange = onToggleAutoplay,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = YtTextPrimary,
                        checkedTrackColor = YtAccentRed,
                        uncheckedTrackColor = YtSurfaceElevated
                    )
                )
            }
        }
    }
}

@Composable
private fun MyTubeShieldsCard(
    preferences: UserPreferences,
    isUpdatingFilters: Boolean,
    onToggleAdBlock: (Boolean) -> Unit,
    onUpdateFiltersClick: () -> Unit
) {
    val formatter = NumberFormat.getIntegerInstance(Locale.US)
    val accent = if (preferences.adBlockEnabled) ShieldOrange else YtTextSecondary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(YtSurfaceElevated)
            .border(
                width = 0.75.dp,
                color = if (preferences.adBlockEnabled) ShieldOrange.copy(alpha = 0.35f) else YtDivider,
                shape = RoundedCornerShape(16.dp)
            )
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "MyTube Shields",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = YtTextPrimary
                    )
                    Text(
                        text = "Block Ads & Trackers",
                        style = MaterialTheme.typography.bodySmall,
                        color = YtTextSecondary
                    )
                }
            }
            Switch(
                checked = preferences.adBlockEnabled,
                onCheckedChange = onToggleAdBlock,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = YtTextPrimary,
                    checkedTrackColor = ShieldOrange,
                    uncheckedTrackColor = YtBackgroundTint()
                )
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ShieldStatBox(
                value = formatter.format(preferences.totalAdsBlocked),
                label = "Ads & trackers blocked",
                modifier = Modifier.weight(1f)
            )
            ShieldStatBox(
                value = "${formatter.format(preferences.filterRuleCount)}",
                label = "rules active",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Filters updated: ${formatUpdatedTime(preferences.filtersLastUpdatedMs)} • Auto-sync every 12h",
            style = MaterialTheme.typography.bodySmall,
            color = YtTextSecondary
        )

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onUpdateFiltersClick,
            enabled = !isUpdatingFilters,
            colors = ButtonDefaults.buttonColors(
                containerColor = YtBackgroundTint(),
                contentColor = YtTextPrimary,
                disabledContainerColor = YtBackgroundTint().copy(alpha = 0.6f),
                disabledContentColor = YtTextSecondary
            ),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
        ) {
            if (isUpdatingFilters) {
                CircularProgressIndicator(
                    color = ShieldOrange,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Updating filters...", fontSize = 13.sp)
            } else {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Update Filters Now", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ShieldStatBox(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(YtBackgroundTint())
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = YtTextPrimary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = YtTextSecondary,
            maxLines = 1
        )
    }
}

private fun formatUpdatedTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Bundled baseline"
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    return formatter.format(Date(timestampMs))
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) YtChipSelectedBg else YtSurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) YtChipSelectedText else YtTextPrimary
        )
    }
}

@Composable
private fun YtBackgroundTint(): Color = Color(0xFF141414)
