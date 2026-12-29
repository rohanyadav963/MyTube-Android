package com.mytube.copy.ui.updater

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mytube.copy.data.cache.CacheCleanupManager
import com.mytube.copy.data.updater.AppReleaseInfo
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary

/**
 * Material 3 dialog presenting available GitHub release notes and a one-click
 * "Update Now" download + FileProvider install flow with live progress (`0% -> 100%`).
 */
@Composable
fun UpdateDialog(
    release: AppReleaseInfo,
    isDownloading: Boolean,
    downloadProgress: Int,
    errorMessage: String? = null,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        containerColor = YtSurfaceElevated,
        shape = RoundedCornerShape(18.dp),
        title = {
            Column {
                Text(
                    text = "Update available (${release.tagName})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = YtTextPrimary
                )
                if (release.apkSizeBytes > 0L) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${release.apkFileName} • ${CacheCleanupManager.formatBytes(release.apkSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = YtTextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = release.releaseNotes.take(1_200),
                    style = MaterialTheme.typography.bodySmall,
                    color = YtTextSecondary
                )
                if (isDownloading) {
                    Spacer(modifier = Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = YtAccentRed,
                        trackColor = YtTextSecondary.copy(alpha = 0.25f)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Downloading update… $downloadProgress%",
                        style = MaterialTheme.typography.labelSmall,
                        color = YtTextPrimary
                    )
                }
                if (!errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = YtAccentRed
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdateNow,
                enabled = !isDownloading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = YtAccentRed,
                    contentColor = YtTextPrimary
                )
            ) {
                Text(if (isDownloading) "Downloading…" else "Update Now")
            }
        },
        dismissButton = {
            if (!isDownloading) {
                TextButton(onClick = onDismiss) {
                    Text("Later", color = YtTextSecondary)
                }
            }
        }
    )
}
