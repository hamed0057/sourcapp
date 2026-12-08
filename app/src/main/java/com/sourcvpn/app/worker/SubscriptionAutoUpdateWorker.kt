package com.sourcvpn.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sourcvpn.app.data.repository.SourcRepository
import java.util.concurrent.TimeUnit

/**
 * Periodically refreshes online subscriptions in the background.
 * If any update fails, previous server configs and quota remain untouched.
 */
class SubscriptionAutoUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = SourcRepository.getInstance(applicationContext)
        val settings = repo.state.value.settings
        if (!settings.autoUpdateEnabled) return Result.success()

        val subs = repo.state.value.subscriptions.filter { !it.isStandalone && it.url.isNotBlank() }
        val now = System.currentTimeMillis()
        for (sub in subs) {
            val intervalMs = sub.updateIntervalHours.coerceAtLeast(1) * 3600L * 1000L
            if (now - sub.lastUpdatedMillis >= intervalMs) {
                repo.refreshSubscription(sub.id)
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "sourcvpn_subscription_auto_update"

        fun schedule(context: Context, enabled: Boolean, intervalHours: Int) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val safeHours = intervalHours.coerceIn(1, 72).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<SubscriptionAutoUpdateWorker>(
                safeHours,
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
