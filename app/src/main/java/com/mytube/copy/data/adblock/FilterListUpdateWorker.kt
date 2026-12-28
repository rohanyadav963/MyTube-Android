package com.mytube.copy.data.adblock

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Brave-style background component updater powered by WorkManager.
 * Refreshes open-source ad-blocking filter lists every 12 hours when connected,
 * plus triggers an immediate one-time sync on first launch if no remote list exists yet.
 */
@HiltWorker
class FilterListUpdateWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val filterRepository: FilterRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val result = filterRepository.updateRemoteFilters()
        return if (result.success) {
            Result.success()
        } else if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    companion object {
        const val PERIODIC_WORK_NAME = "mytube_filter_list_periodic_update"
        const val INITIAL_SYNC_WORK_NAME = "mytube_filter_list_initial_sync"
        private const val UPDATE_INTERVAL_HOURS = 12L
        private const val MAX_RETRY_ATTEMPTS = 3

        fun schedulePeriodicAndInitialSync(
            context: Context,
            needsInitialSync: Boolean
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val periodicRequest = PeriodicWorkRequestBuilder<FilterListUpdateWorker>(
                UPDATE_INTERVAL_HOURS,
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()

            val workManager = WorkManager.getInstance(context)
            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest
            )

            if (needsInitialSync) {
                val initialRequest = OneTimeWorkRequestBuilder<FilterListUpdateWorker>()
                    .setConstraints(constraints)
                    .build()
                workManager.enqueueUniqueWork(
                    INITIAL_SYNC_WORK_NAME,
                    ExistingWorkPolicy.KEEP,
                    initialRequest
                )
            }
        }
    }
}
