package com.mytube.copy.data.cache

import android.content.Context
import com.mytube.copy.data.local.dao.CachedVideoDao
import com.mytube.copy.data.local.dao.WatchHistoryDao
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.data.scraper.HeadlessYouTubeEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class CacheCleanupReport(
    val prunedTempFiles: Int = 0,
    val freedBytes: Long = 0L,
    val remainingCacheBytes: Long = 0L,
    val webViewCacheCleared: Boolean = false
)

/**
 * Enforces strict storage budgets and automatic eviction across:
 * - Coil thumbnail disk cache (max 80 MB LRU, configured in `MyTubeApplication`)
 * - ExoPlayer buffer/temp storage (max 100 MB cap; memory streaming buffers by default)
 * - Headless WebView HTTP/GPU disk cache (cleared once every 24h when idle — NEVER clears cookies!)
 * - Room `cached_videos` (latest 100 rows) and `watch_history` (latest 200 rows)
 * - Temp files inside `cacheDir` older than 24 hours
 */
@Singleton
class CacheCleanupManager internal constructor(
    private val cacheDir: File,
    private val cachedVideoDao: CachedVideoDao,
    private val watchHistoryDao: WatchHistoryDao,
    private val getLastCleanupMs: suspend () -> Long,
    private val saveLastCleanupMs: suspend (Long) -> Unit,
    private val clearWebViewCacheSafely: suspend (onlyIfIdle: Boolean) -> Boolean
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        cachedVideoDao: CachedVideoDao,
        watchHistoryDao: WatchHistoryDao,
        preferencesManager: UserPreferencesManager,
        headlessYouTubeEngine: HeadlessYouTubeEngine
    ) : this(
        cacheDir = context.cacheDir,
        cachedVideoDao = cachedVideoDao,
        watchHistoryDao = watchHistoryDao,
        getLastCleanupMs = { preferencesManager.preferencesFlow.first().lastCacheCleanupMs },
        saveLastCleanupMs = { ts -> preferencesManager.setLastCacheCleanupMs(ts) },
        clearWebViewCacheSafely = { idle -> headlessYouTubeEngine.clearDiskCacheSafely(idle) }
    )

    suspend fun calculateCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        directorySizeBytes(cacheDir)
    }

    /**
     * Lightweight maintenance run for app startup and daily WorkManager jobs.
     * Prunes Room caps, removes temp files older than 24 hours, caps ExoPlayer temp dir at 100 MB,
     * and clears WebView HTTP/GPU disk cache every 24 hours when idle (preserving login cookies).
     */
    suspend fun runScheduledCleanup(nowMs: Long = System.currentTimeMillis()): CacheCleanupReport =
        withContext(Dispatchers.IO) {
            val beforeBytes = directorySizeBytes(cacheDir)

            runCatching { cachedVideoDao.pruneToLatest(MAX_CACHED_HOME_VIDEOS) }
            runCatching { watchHistoryDao.pruneToLatest(MAX_WATCH_HISTORY_ENTRIES) }

            val cutoffMs = nowMs - TEMP_FILE_MAX_AGE_MS
            var removedFiles = 0

            // Delete stale temp files outside Coil's LRU-managed image cache dir.
            removedFiles += deleteStaleFiles(
                root = cacheDir,
                cutoffMs = cutoffMs,
                excludedDirNames = setOf(IMAGE_CACHE_DIR_NAME, EXO_CACHE_DIR_NAME)
            )

            // Cap any ExoPlayer temp/SimpleCache directory if present at 100 MB (LRU by lastModified).
            val exoDir = File(cacheDir, EXO_CACHE_DIR_NAME)
            if (exoDir.exists()) {
                removedFiles += evictDirectoryToCap(exoDir, MAX_MEDIA_CACHE_BYTES)
            }

            // Cap Coil directory defensively in case external OS updates leave extras.
            val imageDir = File(cacheDir, IMAGE_CACHE_DIR_NAME)
            if (imageDir.exists()) {
                removedFiles += evictDirectoryToCap(imageDir, MAX_IMAGE_CACHE_BYTES)
            }

            val lastCleanup = runCatching { getLastCleanupMs() }.getOrDefault(0L)
            var clearedWebView = false
            if (nowMs - lastCleanup >= WEBVIEW_CACHE_INTERVAL_MS) {
                clearedWebView = runCatching { clearWebViewCacheSafely(true) }.getOrDefault(false)
                runCatching { saveLastCleanupMs(nowMs) }
            }

            val afterBytes = directorySizeBytes(cacheDir)
            CacheCleanupReport(
                prunedTempFiles = removedFiles,
                freedBytes = (beforeBytes - afterBytes).coerceAtLeast(0L),
                remainingCacheBytes = afterBytes,
                webViewCacheCleared = clearedWebView
            )
        }

    /**
     * Manual "Clear Cache" action triggered from Account & Settings.
     * Clears image cache, temp files, ExoPlayer temp cache, and WebView disk cache
     * while strictly preserving login cookies, watch history, playlists, and subscriptions.
     */
    suspend fun clearCacheManually(nowMs: Long = System.currentTimeMillis()): CacheCleanupReport =
        withContext(Dispatchers.IO) {
            val beforeBytes = directorySizeBytes(cacheDir)
            val removedFiles = deleteAllChildren(cacheDir)
            val webViewCleared = runCatching { clearWebViewCacheSafely(false) }.getOrDefault(false)
            runCatching { cachedVideoDao.pruneToLatest(MAX_CACHED_HOME_VIDEOS) }
            runCatching { watchHistoryDao.pruneToLatest(MAX_WATCH_HISTORY_ENTRIES) }
            runCatching { saveLastCleanupMs(nowMs) }
            val afterBytes = directorySizeBytes(cacheDir)
            CacheCleanupReport(
                prunedTempFiles = removedFiles,
                freedBytes = (beforeBytes - afterBytes).coerceAtLeast(0L),
                remainingCacheBytes = afterBytes,
                webViewCacheCleared = webViewCleared
            )
        }

    private fun deleteStaleFiles(
        root: File,
        cutoffMs: Long,
        excludedDirNames: Set<String>
    ): Int {
        if (!root.exists() || !root.isDirectory) return 0
        var count = 0
        val children = root.listFiles() ?: return 0
        for (child in children) {
            if (child.isDirectory && child.name in excludedDirNames) continue
            if (child.isDirectory) {
                count += deleteStaleFiles(child, cutoffMs, emptySet())
                if (child.listFiles().isNullOrEmpty() && child.lastModified() < cutoffMs) {
                    if (child.delete()) count++
                }
            } else if (child.lastModified() < cutoffMs) {
                if (child.delete()) count++
            }
        }
        return count
    }

    private fun evictDirectoryToCap(dir: File, maxBytes: Long): Int {
        val files = collectFiles(dir).sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        var deleted = 0
        for (file in files) {
            if (total <= maxBytes) break
            val len = file.length()
            if (file.delete()) {
                total -= len
                deleted++
            }
        }
        return deleted
    }

    private fun deleteAllChildren(root: File): Int {
        if (!root.exists() || !root.isDirectory) return 0
        var count = 0
        val children = root.listFiles() ?: return 0
        for (child in children) {
            if (child.isDirectory) {
                count += deleteAllChildren(child)
            }
            if (child.delete()) count++
        }
        return count
    }

    private fun collectFiles(root: File): List<File> {
        if (!root.exists()) return emptyList()
        if (root.isFile) return listOf(root)
        val result = ArrayList<File>()
        root.listFiles()?.forEach { child ->
            if (child.isFile) result.add(child) else result.addAll(collectFiles(child))
        }
        return result
    }

    private fun directorySizeBytes(root: File): Long {
        if (!root.exists()) return 0L
        if (root.isFile) return root.length()
        return root.listFiles()?.sumOf { directorySizeBytes(it) } ?: 0L
    }

    companion object {
        const val IMAGE_CACHE_DIR_NAME = "mytube_image_cache"
        const val EXO_CACHE_DIR_NAME = "mytube_media_cache"
        const val MAX_IMAGE_CACHE_BYTES = 80L * 1024L * 1024L // 80 MB
        const val MAX_MEDIA_CACHE_BYTES = 100L * 1024L * 1024L // 100 MB
        const val MAX_CACHED_HOME_VIDEOS = 100
        const val MAX_WATCH_HISTORY_ENTRIES = 200
        const val TEMP_FILE_MAX_AGE_MS = 24L * 60L * 60L * 1000L // 24 hours
        const val WEBVIEW_CACHE_INTERVAL_MS = 24L * 60L * 60L * 1000L // 24 hours

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }
    }
}
