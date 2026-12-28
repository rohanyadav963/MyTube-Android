package com.mytube.copy.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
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
    val adBlockEnabled: Boolean = true,
    val totalAdsBlocked: Long = 0L,
    val filterRuleCount: Int = 0,
    val filtersLastUpdatedMs: Long = 0L,
    val customFilterUrl: String = "",
    val lastCacheCleanupMs: Long = 0L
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
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val TOTAL_ADS_BLOCKED = longPreferencesKey("total_ads_blocked")
        val FILTER_RULE_COUNT = intPreferencesKey("filter_rule_count")
        val FILTERS_LAST_UPDATED_MS = longPreferencesKey("filters_last_updated_ms")
        val CUSTOM_FILTER_URL = stringPreferencesKey("custom_filter_url")
        val LAST_CACHE_CLEANUP_MS = longPreferencesKey("last_cache_cleanup_ms")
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
                adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
                totalAdsBlocked = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L,
                filterRuleCount = prefs[Keys.FILTER_RULE_COUNT] ?: 0,
                filtersLastUpdatedMs = prefs[Keys.FILTERS_LAST_UPDATED_MS] ?: 0L,
                customFilterUrl = prefs[Keys.CUSTOM_FILTER_URL] ?: "",
                lastCacheCleanupMs = prefs[Keys.LAST_CACHE_CLEANUP_MS] ?: 0L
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

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.AD_BLOCK_ENABLED] = enabled
        }
    }

    suspend fun incrementAdsBlocked(delta: Long = 1L) {
        if (delta <= 0L) return
        context.myTubeDataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L
            prefs[Keys.TOTAL_ADS_BLOCKED] = current + delta
        }
    }

    suspend fun updateFilterMetadata(ruleCount: Int, updatedAtMs: Long) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.FILTER_RULE_COUNT] = ruleCount
            prefs[Keys.FILTERS_LAST_UPDATED_MS] = updatedAtMs
        }
    }

    suspend fun setCustomFilterUrl(url: String) {
        context.myTubeDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_FILTER_URL] = url.trim()
        }
    }
}
