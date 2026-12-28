package com.mytube.copy.ui.account

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.data.adblock.FilterRepository
import com.mytube.copy.data.adblock.FilterUpdateResult
import com.mytube.copy.data.local.preferences.UserPreferences
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.repository.YouTubeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val preferencesManager: UserPreferencesManager,
    private val adBlockEngine: AdBlockEngine,
    private val filterRepository: FilterRepository,
    private val youtubeRepository: YouTubeRepository
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesManager.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences()
        )

    private val _isUpdatingFilters = MutableStateFlow(false)
    val isUpdatingFilters: StateFlow<Boolean> = _isUpdatingFilters.asStateFlow()

    fun onGoogleLoginConnected() {
        runCatching { CookieManager.getInstance().flush() }
        viewModelScope.launch {
            preferencesManager.setLoggedIn(
                isLoggedIn = true,
                accountEmail = "Google / YouTube session active",
                accountName = "Signed In"
            )
            // Refresh personalized feeds immediately after session connects.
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
            runCatching { youtubeRepository.refreshHomeFeed(FeedCategory.ALL) }
            onComplete()
        }
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        adBlockEngine.isEnabled = enabled
        viewModelScope.launch {
            preferencesManager.setAdBlockEnabled(enabled)
        }
    }

    fun updateFiltersNow(onResult: (FilterUpdateResult) -> Unit) {
        if (_isUpdatingFilters.value) return
        viewModelScope.launch {
            _isUpdatingFilters.value = true
            try {
                val result = filterRepository.updateRemoteFilters()
                onResult(result)
            } finally {
                _isUpdatingFilters.value = false
            }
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
