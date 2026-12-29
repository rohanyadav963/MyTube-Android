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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mytube.copy.domain.model.PlayerState
import com.mytube.copy.ui.account.AccountBottomSheet
import com.mytube.copy.ui.account.AccountViewModel
import com.mytube.copy.ui.account.GoogleLoginScreen
import com.mytube.copy.ui.home.HomeScreen
import com.mytube.copy.ui.library.LibraryScreen
import com.mytube.copy.ui.navigation.AppRoutes
import com.mytube.copy.ui.navigation.MyTubeBottomBar
import com.mytube.copy.ui.navigation.TopLevelDestination
import com.mytube.copy.ui.player.MiniPlayerHeight
import com.mytube.copy.ui.player.PipHelper
import com.mytube.copy.ui.player.PlayerOverlay
import com.mytube.copy.ui.player.PlayerViewModel
import com.mytube.copy.ui.search.SearchScreen
import com.mytube.copy.ui.subscriptions.SubscriptionsScreen
import com.mytube.copy.ui.theme.MyTubeTheme
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.updater.UpdateDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val playerViewModel: PlayerViewModel by viewModels()
    private val accountViewModel: AccountViewModel by viewModels()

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
    onEnterPip: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val accountPrefs by accountViewModel.preferences.collectAsStateWithLifecycle()
    val cacheSizeBytes by accountViewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val isClearingCache by accountViewModel.isClearingCache.collectAsStateWithLifecycle()
    val availableUpdate by accountViewModel.availableUpdate.collectAsStateWithLifecycle()
    val isCheckingUpdate by accountViewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val isDownloadingUpdate by accountViewModel.isDownloadingUpdate.collectAsStateWithLifecycle()
    val downloadProgress by accountViewModel.downloadProgress.collectAsStateWithLifecycle()
    val updateError by accountViewModel.updateError.collectAsStateWithLifecycle()

    var showAccountSheet by remember { mutableStateOf(false) }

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

    availableUpdate?.let { release ->
        UpdateDialog(
            release = release,
            isDownloading = isDownloadingUpdate,
            downloadProgress = downloadProgress,
            errorMessage = updateError,
            onUpdateNow = {
                accountViewModel.downloadAndInstallUpdate { msg -> showMessage(msg) }
            },
            onDismiss = accountViewModel::dismissUpdateDialog
        )
    }

    if (showAccountSheet) {
        AccountBottomSheet(
            preferences = accountPrefs,
            isCheckingUpdate = isCheckingUpdate,
            cacheSizeBytes = cacheSizeBytes,
            isClearingCache = isClearingCache,
            onSignInClick = {
                showAccountSheet = false
                playerViewModel.minimize()
                navController.navigate(AppRoutes.GOOGLE_LOGIN)
            },
            onRefreshSessionClick = {
                accountViewModel.refreshSession { active ->
                    showMessage(
                        if (active) "Session is active" else "Session expired — please sign in again"
                    )
                }
            },
            onSignOutClick = {
                accountViewModel.signOut {
                    showAccountSheet = false
                    showMessage("Signed out")
                }
            },
            onCheckUpdatesClick = {
                accountViewModel.checkForUpdates { release ->
                    if (release == null) {
                        showMessage("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                    } else {
                        showAccountSheet = false
                    }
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

    // Auto-hide bottom bar on scroll down or when expanded/fullscreen/PiP/login
    var bottomBarVisibleByScroll by remember { mutableStateOf(true) }
    val bottomBarScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -10f) bottomBarVisibleByScroll = false
                if (available.y > 10f) bottomBarVisibleByScroll = true
                return Offset.Zero
            }
        }
    }

    val isTopLevelRoute = TopLevelDestination.items.any { it.route == currentRoute }
    val showBottomBar = isTopLevelRoute &&
        bottomBarVisibleByScroll &&
        playerUiState.playerState != PlayerState.EXPANDED &&
        playerUiState.playerState != PlayerState.PIP

    val bottomNavHeight = if (showBottomBar) 58.dp else 0.dp
    val miniPlayerPadding = if (
        playerUiState.playerState == PlayerState.MINIMIZED &&
        currentRoute != AppRoutes.GOOGLE_LOGIN
    ) {
        MiniPlayerHeight
    } else {
        0.dp
    }
    val totalBottomPadding = bottomNavHeight + miniPlayerPadding

    LaunchedEffect(currentRoute) {
        bottomBarVisibleByScroll = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(YtBackground)
            .nestedScroll(bottomBarScrollConnection)
    ) {
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.Home.route,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(TopLevelDestination.Home.route) {
                HomeScreen(
                    bottomContentPadding = totalBottomPadding,
                    isLoggedIn = accountPrefs.isLoggedIn,
                    accountName = accountPrefs.accountName,
                    accountAvatarUrl = accountPrefs.accountAvatarUrl,
                    onAccountClick = { showAccountSheet = true },
                    onVideoClick = { video -> playerViewModel.playVideo(video) },
                    onSearchClick = { navController.navigate(AppRoutes.SEARCH) },
                    onShowMessage = showMessage
                )
            }

            composable(TopLevelDestination.Subscriptions.route) {
                SubscriptionsScreen(
                    bottomContentPadding = totalBottomPadding,
                    isLoggedIn = accountPrefs.isLoggedIn,
                    accountName = accountPrefs.accountName,
                    accountAvatarUrl = accountPrefs.accountAvatarUrl,
                    onAccountClick = { showAccountSheet = true },
                    onVideoClick = { video -> playerViewModel.playVideo(video) },
                    onSearchClick = { navController.navigate(AppRoutes.SEARCH) },
                    onShowMessage = showMessage
                )
            }

            composable(TopLevelDestination.Library.route) {
                LibraryScreen(
                    bottomContentPadding = totalBottomPadding,
                    isLoggedIn = accountPrefs.isLoggedIn,
                    accountName = accountPrefs.accountName,
                    accountAvatarUrl = accountPrefs.accountAvatarUrl,
                    onAccountClick = { showAccountSheet = true },
                    onVideoClick = { video -> playerViewModel.playVideo(video) },
                    onSearchClick = { navController.navigate(AppRoutes.SEARCH) }
                )
            }

            composable(
                route = AppRoutes.SEARCH,
                enterTransition = { slideInHorizontally(initialOffsetX = { it / 3 }) + fadeIn() },
                exitTransition = { slideOutHorizontally(targetOffsetX = { it / 3 }) + fadeOut() },
                popEnterTransition = { fadeIn() },
                popExitTransition = { slideOutHorizontally(targetOffsetX = { it / 3 }) + fadeOut() }
            ) {
                SearchScreen(
                    bottomContentPadding = miniPlayerPadding,
                    onBackClick = { navController.popBackStack() },
                    onVideoClick = { video -> playerViewModel.playVideo(video) },
                    onShowMessage = showMessage
                )
            }

            composable(
                route = AppRoutes.GOOGLE_LOGIN,
                enterTransition = { slideInVertically(initialOffsetY = { it / 3 }) + fadeIn() },
                exitTransition = { slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut() },
                popEnterTransition = { fadeIn() },
                popExitTransition = { slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut() }
            ) {
                GoogleLoginScreen(
                    onLoginSuccess = { name, avatarUrl ->
                        accountViewModel.onGoogleLoginConnected(name, avatarUrl)
                        val label = name?.takeIf { it.isNotBlank() }?.let { "Signed in as $it" } ?: "Account connected"
                        showMessage(label)
                        navController.popBackStack()
                    },
                    onClose = { navController.popBackStack() }
                )
            }
        }

        // Auto-hiding Bottom Navigation Bar
        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            MyTubeBottomBar(
                currentRoute = currentRoute,
                onNavigate = { destination ->
                    if (currentRoute != destination.route) {
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            )
        }

        // Root Player Overlay above navigation graph (hidden only on Google login route)
        if (currentRoute != AppRoutes.GOOGLE_LOGIN) {
            PlayerOverlay(
                viewModel = playerViewModel,
                bottomNavHeight = bottomNavHeight,
                onShowMessage = showMessage,
                onEnterPipRequested = onEnterPip,
                modifier = Modifier.fillMaxSize()
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = totalBottomPadding + 12.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = YtSurfaceElevated,
                contentColor = YtTextPrimary
            )
        }
    }
}
