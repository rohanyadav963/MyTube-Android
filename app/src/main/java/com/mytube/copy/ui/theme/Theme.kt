package com.mytube.copy.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val MyTubeDarkColorScheme = darkColorScheme(
    primary = YtAccentRed,
    onPrimary = YtTextPrimary,
    secondary = YtChipSelectedBg,
    onSecondary = YtChipSelectedText,
    background = YtBackground,
    onBackground = YtTextPrimary,
    surface = YtBackground,
    onSurface = YtTextPrimary,
    surfaceVariant = YtSurfaceElevated,
    onSurfaceVariant = YtTextSecondary,
    surfaceContainerLowest = YtBackground,
    surfaceContainerLow = YtSurface,
    surfaceContainer = YtSurface,
    surfaceContainerHigh = YtSurfaceElevated,
    surfaceContainerHighest = YtSurfacePressed,
    outline = YtDivider,
    outlineVariant = YtDivider,
    error = YtAccentRed,
    onError = YtTextPrimary
)

@Composable
fun MyTubeTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = YtBackground.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = YtBackground.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    MaterialTheme(
        colorScheme = MyTubeDarkColorScheme,
        typography = MyTubeTypography,
        content = content
    )
}
