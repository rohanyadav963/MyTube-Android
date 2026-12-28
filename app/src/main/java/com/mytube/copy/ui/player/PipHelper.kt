package com.mytube.copy.ui.player

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import com.mytube.copy.R

object PipHelper {
    const val ACTION_PIP_CONTROL = "com.mytube.copy.action.PIP_CONTROL"
    const val EXTRA_CONTROL_TYPE = "control_type"
    const val CONTROL_PLAY_PAUSE = 1
    const val CONTROL_NEXT = 2

    fun buildParams(activity: Activity, isPlaying: Boolean): PictureInPictureParams {
        val actions = listOf(
            createAction(
                activity = activity,
                requestCode = CONTROL_PLAY_PAUSE,
                controlType = CONTROL_PLAY_PAUSE,
                iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                title = activity.getString(
                    if (isPlaying) R.string.pip_action_pause else R.string.pip_action_play
                )
            ),
            createAction(
                activity = activity,
                requestCode = CONTROL_NEXT,
                controlType = CONTROL_NEXT,
                iconRes = android.R.drawable.ic_media_next,
                title = activity.getString(R.string.pip_action_next)
            )
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(actions)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(isPlaying)
        }
        return builder.build()
    }

    private fun createAction(
        activity: Activity,
        requestCode: Int,
        controlType: Int,
        iconRes: Int,
        title: String
    ): RemoteAction {
        val intent = Intent(ACTION_PIP_CONTROL).apply {
            setPackage(activity.packageName)
            putExtra(EXTRA_CONTROL_TYPE, controlType)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            activity,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteAction(
            Icon.createWithResource(activity, iconRes),
            title,
            title,
            pendingIntent
        )
    }

    fun enterPip(activity: Activity, isPlaying: Boolean): Boolean {
        return try {
            activity.enterPictureInPictureMode(buildParams(activity, isPlaying))
        } catch (_: IllegalStateException) {
            false
        }
    }

    fun updatePipParams(activity: Activity, isPlaying: Boolean) {
        try {
            activity.setPictureInPictureParams(buildParams(activity, isPlaying))
        } catch (_: IllegalStateException) {
            // Safe no-op when PiP is not supported or activity is finishing.
        }
    }
}
