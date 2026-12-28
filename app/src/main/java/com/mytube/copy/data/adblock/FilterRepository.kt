package com.mytube.copy.data.adblock

import android.content.Context
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class FilterUpdateResult(
    val success: Boolean,
    val ruleCount: Int,
    val sourcesSucceeded: Int,
    val sourcesTotal: Int,
    val message: String
)

/**
 * Manages bundled baseline filters, remote open-source filter list downloads via OkHttp,
 * integrity validation (non-HTML + minimum rule count), atomic replacement of
 * `filesDir/adblock/active_filters.txt`, and lock-free hot-reloading of [AdBlockEngine].
 */
@Singleton
class FilterRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val adBlockEngine: AdBlockEngine,
    private val preferencesManager: UserPreferencesManager
) {
    private val adBlockDir: File by lazy {
        File(context.filesDir, "adblock").apply { mkdirs() }
    }

    val activeFilterFile: File
        get() = File(adBlockDir, ACTIVE_FILTERS_FILE)

    fun hasDownloadedRemoteList(): Boolean {
        return activeFilterFile.exists() && activeFilterFile.length() > 1_024L
    }

    /**
     * Loads active rules immediately from local disk (`active_filters.txt`) when available,
     * falling back to bundled `assets/default_filters.txt` so ad-blocking works offline at cold start.
     */
    suspend fun loadInitialFilters(): Int = withContext(Dispatchers.IO) {
        val prefs = preferencesManager.preferencesFlow.first()
        adBlockEngine.isEnabled = prefs.adBlockEnabled

        val bundled = readBundledFilters()
        val sourceText = if (hasDownloadedRemoteList()) {
            runCatching { activeFilterFile.readText(Charsets.UTF_8) }
                .getOrNull()
                ?.takeIf { isValidFilterPayload(it, MIN_ACTIVE_RULES) }
                ?.let { "$bundled\n$it" }
                ?: bundled
        } else {
            bundled
        }

        val count = adBlockEngine.loadRulesFromText(sourceText)
        val updatedAt = if (hasDownloadedRemoteList()) activeFilterFile.lastModified() else prefs.filtersLastUpdatedMs
        preferencesManager.updateFilterMetadata(count, updatedAt)
        count
    }

    /**
     * Downloads, validates, merges, atomically persists, and hot-reloads remote filter lists.
     */
    suspend fun updateRemoteFilters(): FilterUpdateResult = withContext(Dispatchers.IO) {
        val prefs = preferencesManager.preferencesFlow.first()
        val sources = buildList {
            addAll(DEFAULT_REMOTE_SOURCES)
            val custom = prefs.customFilterUrl.trim()
            if (custom.startsWith("https://", ignoreCase = true)) {
                add(custom)
            }
        }.distinct()

        val downloadedParts = mutableListOf<String>()
        var succeeded = 0

        for (url in sources) {
            val payload = fetchUrl(url)
            if (payload != null && isValidFilterPayload(payload, MIN_REMOTE_SOURCE_RULES)) {
                downloadedParts.add("! Source: $url\n$payload")
                succeeded++
            }
        }

        if (downloadedParts.isEmpty()) {
            return@withContext FilterUpdateResult(
                success = false,
                ruleCount = adBlockEngine.activeRuleCount,
                sourcesSucceeded = 0,
                sourcesTotal = sources.size,
                message = "Could not download valid filter lists"
            )
        }

        val bundled = readBundledFilters()
        val merged = buildString {
            append(bundled)
            append('\n')
            downloadedParts.forEach { part ->
                append(part)
                append('\n')
            }
        }

        // Write atomically to prevent partial/corrupted filter files if the process is killed.
        val tempFile = File(adBlockDir, "$ACTIVE_FILTERS_FILE.tmp")
        val written = runCatching {
            tempFile.writeText(merged, Charsets.UTF_8)
            if (activeFilterFile.exists()) {
                activeFilterFile.delete()
            }
            if (!tempFile.renameTo(activeFilterFile)) {
                activeFilterFile.writeText(merged, Charsets.UTF_8)
                tempFile.delete()
            }
            true
        }.getOrDefault(false)

        if (!written) {
            return@withContext FilterUpdateResult(
                success = false,
                ruleCount = adBlockEngine.activeRuleCount,
                sourcesSucceeded = succeeded,
                sourcesTotal = sources.size,
                message = "Failed to save filter list locally"
            )
        }

        val ruleCount = adBlockEngine.loadRulesFromText(merged)
        val now = System.currentTimeMillis()
        preferencesManager.updateFilterMetadata(ruleCount = ruleCount, updatedAtMs = now)

        FilterUpdateResult(
            success = true,
            ruleCount = ruleCount,
            sourcesSucceeded = succeeded,
            sourcesTotal = sources.size,
            message = "Filter lists updated"
        )
    }

    private fun readBundledFilters(): String {
        return runCatching {
            context.assets.open(DEFAULT_ASSET_FILE).bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private fun fetchUrl(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "MyTube-Android-Shields/1.0")
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }

    companion object {
        const val ACTIVE_FILTERS_FILE = "active_filters.txt"
        const val DEFAULT_ASSET_FILE = "default_filters.txt"
        const val MIN_REMOTE_SOURCE_RULES = 50
        const val MIN_ACTIVE_RULES = 20

        val DEFAULT_REMOTE_SOURCES = listOf(
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=1&mimetype=plaintext",
            "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt",
            "https://easylist.to/easylist/easylist.txt"
        )

        /**
         * Validates that a downloaded payload is plain text (not an HTML error/captive-portal page)
         * and contains at least [minRules] non-comment rule lines.
         */
        fun isValidFilterPayload(payload: String, minRules: Int = MIN_REMOTE_SOURCE_RULES): Boolean {
            if (payload.isBlank()) return false
            val head = payload.trimStart().take(128).lowercase()
            if (head.startsWith("<!doctype html") || head.startsWith("<html") || head.startsWith("<head")) {
                return false
            }
            var ruleLines = 0
            payload.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("!") && !trimmed.startsWith("[")) {
                    ruleLines++
                    if (ruleLines >= minRules) return true
                }
            }
            return false
        }
    }
}
