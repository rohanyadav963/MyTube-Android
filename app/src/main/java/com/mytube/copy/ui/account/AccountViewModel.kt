package com.mytube.copy.ui.account

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mytube.copy.data.local.preferences.UserPreferences
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val preferencesManager: UserPreferencesManager
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesManager.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences()
        )

    fun onGoogleLoginConnected() {
        runCatching { CookieManager.getInstance().flush() }
        viewModelScope.launch {
            preferencesManager.setLoggedIn(
                isLoggedIn = true,
                accountEmail = "Google / YouTube session active",
                accountName = "MyTube Member"
            )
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
            onComplete()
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
