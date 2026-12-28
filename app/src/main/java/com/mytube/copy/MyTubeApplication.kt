package com.mytube.copy

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.mytube.copy.data.adblock.FilterListUpdateWorker
import com.mytube.copy.data.adblock.FilterRepository
import com.mytube.copy.data.cache.CacheCleanupManager
import com.mytube.copy.data.cache.CacheCleanupWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class MyTubeApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var filterRepository: FilterRepository

    @Inject
    lateinit var cacheCleanupManager: CacheCleanupManager

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        // Hydrate ad-block filters and run non-blocking cache maintenance off the main thread.
        appScope.launch {
            filterRepository.loadInitialFilters()
            FilterListUpdateWorker.schedulePeriodicAndInitialSync(
                context = this@MyTubeApplication,
                needsInitialSync = !filterRepository.hasDownloadedRemoteList()
            )
            runCatching { cacheCleanupManager.runScheduledCleanup() }
            runCatching { CacheCleanupWorker.scheduleDaily(this@MyTubeApplication) }
        }
    }

    private fun installCrashLogger() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                Log.e("MyTubeCrash", "Uncaught exception on thread=${thread.name}", throwable)
                val logDir = File(filesDir, "logs").apply { mkdirs() }
                val crashFile = File(logDir, "last_crash.log")
                val entry = "${System.currentTimeMillis()} [${thread.name}] ${Log.getStackTraceString(throwable)}\n"
                // Keep crash log bounded (< 64 KB).
                crashFile.writeText(entry.take(64 * 1024))
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve(CacheCleanupManager.IMAGE_CACHE_DIR_NAME))
                    .maxSizeBytes(CacheCleanupManager.MAX_IMAGE_CACHE_BYTES)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
