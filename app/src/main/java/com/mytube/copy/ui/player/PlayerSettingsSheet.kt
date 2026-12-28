package com.mytube.copy.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurface
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary

private enum class SettingsPage { MAIN, QUALITY, SPEED }

private val speedOptions = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettingsSheet(
    selectedQuality: String,
    availableQualities: List<String>,
    playbackSpeed: Float,
    captionsEnabled: Boolean,
    captionsAvailable: Boolean,
    initialSpeedOnly: Boolean = false,
    onSelectQuality: (String) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleCaptions: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember(initialSpeedOnly) {
        mutableStateOf(if (initialSpeedOnly) SettingsPage.SPEED else SettingsPage.MAIN)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = YtSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            when (page) {
                SettingsPage.MAIN -> {
                    Text(
                        text = "Playback settings",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = YtTextPrimary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(6.dp))

                    SettingsOptionRow(
                        icon = Icons.Outlined.HighQuality,
                        title = "Quality",
                        value = selectedQuality,
                        onClick = { page = SettingsPage.QUALITY }
                    )
                    SettingsOptionRow(
                        icon = Icons.Outlined.Speed,
                        title = "Playback speed",
                        value = if (playbackSpeed == 1.0f) "Normal" else "${playbackSpeed}x",
                        onClick = { page = SettingsPage.SPEED }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = captionsAvailable) { onToggleCaptions() }
                            .padding(horizontal = 6.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.ClosedCaption,
                                contentDescription = null,
                                tint = if (captionsAvailable) YtTextPrimary else YtTextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Captions",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (captionsAvailable) YtTextPrimary else YtTextSecondary
                                )
                                if (!captionsAvailable) {
                                    Text(
                                        text = "Not available for this stream",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = YtTextSecondary
                                    )
                                }
                            }
                        }
                        Switch(
                            checked = captionsEnabled && captionsAvailable,
                            onCheckedChange = { if (captionsAvailable) onToggleCaptions() },
                            enabled = captionsAvailable,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = YtTextPrimary,
                                checkedTrackColor = YtAccentRed,
                                uncheckedTrackColor = YtSurfaceElevated
                            )
                        )
                    }
                }

                SettingsPage.QUALITY -> {
                    Text(
                        text = "Quality",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = YtTextPrimary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    availableQualities.forEach { q ->
                        SelectableSheetRow(
                            label = q,
                            selected = q == selectedQuality,
                            onClick = {
                                onSelectQuality(q)
                                onDismiss()
                            }
                        )
                    }
                }

                SettingsPage.SPEED -> {
                    Text(
                        text = "Playback speed",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = YtTextPrimary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    speedOptions.forEach { speed ->
                        val label = if (speed == 1.0f) "Normal (1.0x)" else "${speed}x"
                        SelectableSheetRow(
                            label = label,
                            selected = speed == playbackSpeed,
                            onClick = {
                                onSelectSpeed(speed)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsOptionRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 14.dp),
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
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = YtTextPrimary
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = YtTextSecondary
        )
    }
}

@Composable
private fun SelectableSheetRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = "Selected",
                tint = YtTextPrimary,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Spacer(modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = YtTextPrimary
        )
    }
}
