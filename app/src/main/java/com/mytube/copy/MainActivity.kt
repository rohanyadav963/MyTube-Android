package com.mytube.copy

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.data.adblock.YouTubeScriptletProvider
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.data.scraper.HeadlessYouTubeEngine
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.ui.account.AccountBottomSheet
import com.mytube.copy.ui.account.AccountViewModel
import com.mytube.copy.ui.account.GoogleLoginScreen
import com.mytube.copy.ui.hybrid.HybridMainScreen
import com.mytube.copy.ui.player.PipHelper
import com.mytube.copy.ui.player.PlayerViewModel
import com.mytube.copy.ui.theme.MyTubeTheme
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val playerViewModel: PlayerViewModel by viewModels()
    private val accountViewModel: AccountViewModel by viewModels()

    @Inject
    lateinit var headlessYouTubeEngine: HeadlessYouTubeEngine

    @Inject
    lateinit var adBlockEngine: AdBlockEngine

    @Inject
    lateinit var scriptletProvider: YouTubeScriptletProvider

    @Inject
    lateinit var preferencesManager: UserPreferencesManager

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != PipHelper.ACTION_PIP_CONTROL) return
            when (intent.getIntExtra(PipHelper.EXTRA_CONTROL_TYPE, -1)) {
                PipHelper.CONTROL_PLAY_PAUSE -> playerViewModel.togglePlayPause()
                PipHelper.CONTROL_NEXT -> playerViewModel.playNext()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        headlessYouTubeEngine.attachHost(this)

        val filter = IntentFilter(PipHelper.ACTION_PIP_CONTROL)
        ContextCompat.registerReceiver(
            this,
            pipReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            MyTubeTheme {
                MyTubeAppShell(
                    playerViewModel = playerViewModel,
                    accountViewModel = accountViewModel,
                    adBlockEngine = adBlockEngine,
                    scriptletProvider = scriptletProvider,
                    preferencesManager = preferencesManager,
                    onEnterPip = {
                        PipHelper.enterPip(this, playerViewModel.uiState.value.isPlaying)
                    }
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = playerViewModel.uiState.value
        if (state.currentVideo != null &&
            state.playerState != PlayerState.HIDDEN &&
            state.isPlaying
        ) {
            PipHelper.enterPip(this, isPlaying = true)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        playerViewModel.onPipModeChanged(isInPictureInPictureMode)
    }

    override fun onStop() {
        super.onStop()
        val isInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
        if (!isInPip && !isChangingConfigurations) {
            playerViewModel.pausePlayback()
        }
    }

    override fun onDestroy() {
        headlessYouTubeEngine.detachHost(this)
        try {
            unregisterReceiver(pipReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver was already unregistered.
        }
        super.onDestroy()
    }
}

@Composable
private fun MyTubeAppShell(
    playerViewModel: PlayerViewModel,
    accountViewModel: AccountViewModel,
    adBlockEngine: AdBlockEngine,
    scriptletProvider: YouTubeScriptletProvider,
    preferencesManager: UserPreferencesManager,
    onEnterPip: () -> Unit
) {
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val accountPrefs by accountViewModel.preferences.collectAsStateWithLifecycle()
    val isUpdatingFilters by accountViewModel.isUpdatingFilters.collectAsStateWithLifecycle()
    val cacheSizeBytes by accountViewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val isClearingCache by accountViewModel.isClearingCache.collectAsStateWithLifecycle()

    var showAccountSheet by remember { mutableStateOf(false) }
    var showGoogleLogin by remember { mutableStateOf(false) }
    var sessionReloadSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(showAccountSheet) {
        if (showAccountSheet) {
            accountViewModel.refreshCacheSize()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = remember {
        { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    if (showAccountSheet) {
        AccountBottomSheet(
            preferences = accountPrefs,
            isUpdatingFilters = isUpdatingFilters,
            cacheSizeBytes = cacheSizeBytes,
            isClearingCache = isClearingCache,
            onSignInClick = {
                showAccountSheet = false
                playerViewModel.minimize()
                showGoogleLogin = true
            },
            onRefreshSessionClick = {
                accountViewModel.refreshSession { active ->
                    if (active) sessionReloadSignal++
                    showMessage(
                        if (active) "Session is active" else "Session expired — please sign in again"
                    )
                }
            },
            onSignOutClick = {
                accountViewModel.signOut {
                    showAccountSheet = false
                    sessionReloadSignal++
                    showMessage("Signed out")
                }
            },
            onToggleAdBlock = { enabled ->
                accountViewModel.setAdBlockEnabled(enabled)
                showMessage(if (enabled) "MyTube Shields enabled" else "MyTube Shields paused")
            },
            onUpdateFiltersClick = {
                accountViewModel.updateFiltersNow { result ->
                    showMessage(
                        if (result.success) {
                            "Filter lists updated (${result.ruleCount} rules active)"
                        } else {
                            result.message
                        }
                    )
                }
            },
            onClearCacheClick = {
                accountViewModel.clearCacheNow { report ->
                    val freed = com.mytube.copy.data.cache.CacheCleanupManager.formatBytes(report.freedBytes)
                    showMessage("Cache cleared ($freed freed)")
                }
            },
            onSelectQuality = { quality ->
                accountViewModel.setDefaultQuality(quality)
                playerViewModel.selectQuality(quality)
            },
            onToggleAutoplay = { enabled ->
                accountViewModel.setAutoplayEnabled(enabled)
                if (playerUiState.autoplayEnabled != enabled) {
                    playerViewModel.toggleAutoplay()
                }
            },
            onSelectSpeed = { speed ->
                accountViewModel.setDefaultSpeed(speed)
                playerViewModel.setPlaybackSpeed(speed)
            },
            onDismiss = { showAccountSheet = false }
        )
    }

    // Keep system PiP params synced with Play/Pause state
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(playerUiState.isPlaying, playerUiState.playerState) {
        val activity = context as? ComponentActivity ?: return@LaunchedEffect
        if (playerUiState.playerState != PlayerState.HIDDEN) {
            PipHelper.updatePipParams(activity, playerUiState.isPlaying)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(YtBackground)
    ) {
        HybridMainScreen(
            playerViewModel = playerViewModel,
            accountPrefs = accountPrefs,
            adBlockEngine = adBlockEngine,
            scriptletProvider = scriptletProvider,
            preferencesManager = preferencesManager,
            sessionReloadSignal = sessionReloadSignal,
            onAccountClick = { showAccountSheet = true },
            onEnterPipRequested = onEnterPip,
            onShowMessage = showMessage
        )

        AnimatedVisibility(
            visible = showGoogleLogin,
            enter = slideInVertically(initialOffsetY = { it / 3 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            GoogleLoginScreen(
                onLoginSuccess = { name, avatarUrl ->
                    accountViewModel.onGoogleLoginConnected(name, avatarUrl)
                    val label = name?.takeIf { it.isNotBlank() }?.let { "Signed in as $it" } ?: "Account connected"
                    showMessage(label)
                    sessionReloadSignal++
                    showGoogleLogin = false
                },
                onClose = { showGoogleLogin = false }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (playerUiState.playerState == PlayerState.MINIMIZED) 138.dp else 72.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = YtSurfaceElevated,
                contentColor = YtTextPrimary
            )
        }
    }
}
