package com.mytube.copy.data.cache

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Daily background maintenance worker enforcing MyTube storage budgets and temp cache hygiene.
 */
@HiltWorker
class CacheCleanupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val cacheCleanupManager: CacheCleanupManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return runCatching {
            cacheCleanupManager.runScheduledCleanup()
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        const val PERIODIC_WORK_NAME = "mytube_daily_cache_cleanup"
        private const val INTERVAL_HOURS = 24L

        fun scheduleDaily(context: Context) {
            val request = PeriodicWorkRequestBuilder<CacheCleanupWorker>(
                INTERVAL_HOURS,
                TimeUnit.HOURS
            ).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
