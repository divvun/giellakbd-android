package no.divvun.proofing

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Starts a run that installs and updates the proofing packages, which goes on after the worker ends. */
class UpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        withContext(Dispatchers.Main) { ProofingPackages.refresh() }
        return Result.success()
    }

    companion object {
        private const val DAILY = "proofing-daily"
        private const val ONCE = "proofing-once"

        fun scheduleDaily(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.UNMETERED)
                            .setRequiresBatteryNotLow(true)
                            .setRequiresStorageNotLow(true)
                            .build())
                    .build()
            WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** As soon as there is a network. A retry already waiting is left to wait. */
        fun scheduleNow(context: Context) = scheduleOnce(context, 0, ExistingWorkPolicy.KEEP)

        fun scheduleRetry(context: Context) = scheduleOnce(context, 1, ExistingWorkPolicy.REPLACE)

        private fun scheduleOnce(context: Context, hours: Long, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<UpdateWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInitialDelay(hours, TimeUnit.HOURS)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONCE, policy, request)
        }
    }
}
