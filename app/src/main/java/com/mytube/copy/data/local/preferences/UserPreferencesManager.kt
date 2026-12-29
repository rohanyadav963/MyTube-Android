package com.mytube.copy.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.myTubeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mytube_user_preferences"
)

data class UserPreferences(
    val isLoggedIn: Boolean = false,
    val accountEmail: String? = null,
    val accountName: String? = null,
    val accountAvatarUrl: String? = null,
    val defaultPlaybackQuality: String = "Auto",
    val autoplayEnabled: Boolean = true,
    val defaultPlaybackSpeed: Float = 1.0f,
    val lastSessionCheckMs: Long = 0L,
    val lastCacheCleanupMs: Long = 0L,
    val lastUpdateCheckMs: Long = 0L
)

@Singleton
class UserPreferencesManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private object Keys {
        val IS_LOGGED_IN = booleanPreferencesKey("is_logged_in")
        val ACCOUNT_EMAIL = stringPreferencesKey("account_email")
        val ACCOUNT_NAME = stringPreferencesKey("account_name")
        val ACCOUNT_AVATAR_URL = stringPreferencesKey("account_avatar_url")
        val DEFAULT_PLAYBACK_QUALITY = stringPreferencesKey("default_playback_quality")
        val AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val LAST_SESSION_CHECK_MS = longPreferencesKey("last_session_check_ms")
        val LAST_CACHE_CLEANUP_MS = longPreferencesKey("last_cache_cleanup_ms")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
    }

    val preferencesFlow: Flow<UserPreferences> = context.myTubeDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserPreferences(
                isLoggedIn = prefs[Keys.IS_LOGGED_IN] ?: false,
                accountEmail = prefs[Keys.ACCOUNT_EMAIL],
                accountName = prefs[Keys.ACCOUNT_NAME],
                accountAvatarUrl = prefs[Keys.ACCOUNT_AVATAR_URL],
                defaultPlaybackQuality = prefs[Keys.DEFAULT_PLAYBACK_QUALITY] ?: "Auto",
                autoplayEnabled = prefs[Keys.AUTOPLAY_ENABLED] ?: true,
                defaultPlaybackSpeed = prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: 1.0f,
                lastSessionCheckMs = prefs[Keys.LAST_SESSION_CHECK_MS] ?: 0L,
                lastCacheCleanupMs = prefs[Keys.LAST_CACHE_CLEANUP_MS] ?: 0L,
                lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
            )
        }

    suspend fun setLoggedIn(
        isLoggedIn: Boolean,
        accountEmail: String? = null,
        accountName: String? = null,
        accountAvatarUrl: String? = null
    ) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.IS_LOGGED_IN] = isLoggedIn
            if (isLoggedIn) {
                if (!accountEmail.isNullOrBlank()) prefs[Keys.ACCOUNT_EMAIL] = accountEmail
                if (!accountName.isNullOrBlank()) prefs[Keys.ACCOUNT_NAME] = accountName
                if (!accountAvatarUrl.isNullOrBlank()) {
                    prefs[Keys.ACCOUNT_AVATAR_URL] = accountAvatarUrl
                }
                prefs[Keys.LAST_SESSION_CHECK_MS] = System.currentTimeMillis()
            } else {
                prefs.remove(Keys.ACCOUNT_EMAIL)
                prefs.remove(Keys.ACCOUNT_NAME)
                prefs.remove(Keys.ACCOUNT_AVATAR_URL)
                prefs[Keys.LAST_SESSION_CHECK_MS] = 0L
            }
        }
    }

    suspend fun setLastCacheCleanupMs(timestampMs: Long) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.LAST_CACHE_CLEANUP_MS] = timestampMs
        }
    }

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK_MS] = timestampMs
        }
    }

    suspend fun updateSessionCheckTimestamp(timestampMs: Long = System.currentTimeMillis()) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.LAST_SESSION_CHECK_MS] = timestampMs
        }
    }

    suspend fun setDefaultPlaybackQuality(quality: String) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PLAYBACK_QUALITY] = quality
        }
    }

    suspend fun setAutoplayEnabled(enabled: Boolean) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.AUTOPLAY_ENABLED] = enabled
        }
    }

    suspend fun setDefaultPlaybackSpeed(speed: Float) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f)
        }
    }
}
