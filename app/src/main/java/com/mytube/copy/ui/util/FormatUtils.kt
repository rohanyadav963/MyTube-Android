package com.mytube.copy.ui.util

import android.content.Context
import android.content.Intent
import com.mytube.copy.domain.model.VideoItem
import java.util.Locale

object FormatUtils {
    fun formatCount(count: Long): String {
        return when {
            count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
                .replace(".0M", "M")
            count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
                .replace(".0K", "K")
            else -> count.toString()
        }
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun shareVideo(context: Context, video: VideoItem) {
        val shareText = "${video.title}\nby ${video.channelName}\nhttps://mytube.app/watch?v=${video.id}"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, video.title)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(intent, "Share video")
        context.startActivity(chooser)
    }
}
