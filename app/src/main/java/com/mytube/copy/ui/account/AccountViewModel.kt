package com.mytube.copy.ui.account

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.data.cache.CacheCleanupManager
import com.mytube.copy.data.cache.CacheCleanupReport
import com.mytube.copy.data.local.preferences.UserPreferences
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.data.updater.AppReleaseInfo
import com.mytube.copy.data.updater.GitHubAppUpdater
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.repository.YouTubeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val preferencesManager: UserPreferencesManager,
    private val youtubeRepository: YouTubeRepository,
    private val cacheCleanupManager: CacheCleanupManager,
    private val appUpdater: GitHubAppUpdater
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesManager.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences()
        )

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _isClearingCache = MutableStateFlow(false)
    val isClearingCache: StateFlow<Boolean> = _isClearingCache.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppReleaseInfo?>(null)
    val availableUpdate: StateFlow<AppReleaseInfo?> = _availableUpdate.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _isDownloadingUpdate = MutableStateFlow(false)
    val isDownloadingUpdate: StateFlow<Boolean> = _isDownloadingUpdate.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0)
    val downloadProgress: StateFlow<Int> = _downloadProgress.asStateFlow()

    private val _updateError = MutableStateFlow<String?>(null)
    val updateError: StateFlow<String?> = _updateError.asStateFlow()

    init {
        refreshCacheSize()
        checkForUpdatesIfDue()
    }

    fun onGoogleLoginConnected(accountName: String? = null, accountAvatarUrl: String? = null) {
        runCatching { CookieManager.getInstance().flush() }
        viewModelScope.launch {
            preferencesManager.setLoggedIn(
                isLoggedIn = true,
                accountEmail = "Google / YouTube session active",
                accountName = accountName?.takeIf { it.isNotBlank() } ?: "Signed In",
                accountAvatarUrl = accountAvatarUrl?.takeIf { it.isNotBlank() }
            )
            runCatching { youtubeRepository.clearHomeCache() }
            runCatching { youtubeRepository.refreshHomeFeed(FeedCategory.ALL) }
            runCatching { youtubeRepository.refreshHomeFeed(FeedCategory.SUBSCRIPTIONS) }
        }
    }

    fun refreshSession(onResult: (Boolean) -> Unit) {
        val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
        val hasCookies = cookieManager != null && SessionCookieUtils.YOUTUBE_COOKIE_ORIGINS.any { origin ->
            SessionCookieUtils.hasYouTubeSessionCookies(cookieManager.getCookie(origin))
        }
        runCatching { cookieManager?.flush() }
        viewModelScope.launch {
            if (hasCookies) {
                preferencesManager.updateSessionCheckTimestamp()
            } else {
                preferencesManager.setLoggedIn(isLoggedIn = false)
            }
            onResult(hasCookies)
        }
    }

    fun signOut(onComplete: () -> Unit) {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies {
                cookieManager.flush()
            }
            cookieManager.flush()
        }
        viewModelScope.launch {
            preferencesManager.setLoggedIn(isLoggedIn = false)
            runCatching { youtubeRepository.clearHomeCache() }
            runCatching { youtubeRepository.refreshHomeFeed(FeedCategory.ALL) }
            onComplete()
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSizeBytes.value = runCatching {
                cacheCleanupManager.calculateCacheSizeBytes()
            }.getOrDefault(0L)
        }
    }

    fun clearCacheNow(onComplete: (CacheCleanupReport) -> Unit) {
        if (_isClearingCache.value) return
        viewModelScope.launch {
            _isClearingCache.value = true
            try {
                val report = cacheCleanupManager.clearCacheManually()
                _cacheSizeBytes.value = report.remainingCacheBytes
                onComplete(report)
            } finally {
                _isClearingCache.value = false
            }
        }
    }

    /**
     * Silent background update check run at most once every 12 hours on app launch.
     */
    fun checkForUpdatesIfDue() {
        viewModelScope.launch {
            val lastCheck = runCatching { preferencesManager.preferencesFlow.first().lastUpdateCheckMs }
                .getOrDefault(0L)
            val now = System.currentTimeMillis()
            if (now - lastCheck < GitHubAppUpdater.AUTO_CHECK_INTERVAL_MS) return@launch
            checkForUpdates(onResult = null)
        }
    }

    fun checkForUpdates(onResult: ((AppReleaseInfo?) -> Unit)? = null) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            _updateError.value = null
            try {
                val release = appUpdater.checkForUpdate()
                preferencesManager.setLastUpdateCheckMs(System.currentTimeMillis())
                _availableUpdate.value = release
                onResult?.invoke(release)
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun downloadAndInstallUpdate(onError: (String) -> Unit = {}) {
        val release = _availableUpdate.value ?: return
        if (_isDownloadingUpdate.value) return
        viewModelScope.launch {
            _isDownloadingUpdate.value = true
            _downloadProgress.value = 0
            _updateError.value = null
            try {
                val apkFile = appUpdater.downloadApk(release) { pct ->
                    _downloadProgress.value = pct
                }
                val launched = appUpdater.launchApkInstaller(apkFile)
                if (!launched) {
                    val msg = "Could not open installer. Check 'Install unknown apps' permission."
                    _updateError.value = msg
                    onError(msg)
                }
            } catch (t: Throwable) {
                val msg = t.message ?: "Update download failed."
                _updateError.value = msg
                onError(msg)
            } finally {
                _isDownloadingUpdate.value = false
            }
        }
    }

    fun dismissUpdateDialog() {
        if (!_isDownloadingUpdate.value) {
            _availableUpdate.value = null
            _updateError.value = null
        }
    }

    fun setDefaultQuality(quality: String) {
        viewModelScope.launch { preferencesManager.setDefaultPlaybackQuality(quality) }
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setAutoplayEnabled(enabled) }
    }

    fun setDefaultSpeed(speed: Float) {
        viewModelScope.launch { preferencesManager.setDefaultPlaybackSpeed(speed) }
    }
}
