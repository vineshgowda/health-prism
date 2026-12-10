package com.vinesh.healthprism.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vinesh.healthprism.HealthPrismApp
import java.time.ZonedDateTime

class MorningWakeProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val req = OneTimeWorkRequestBuilder<MorningWakeProbeWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "health_prism_morning_probe",
            ExistingWorkPolicy.REPLACE,
            req
        )
    }
}

class MorningWakeProbeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? HealthPrismApp ?: return Result.failure()
        val now = ZonedDateTime.now()
        val syncResult = app.syncCoordinator.syncRecent("WAKEUP_CHECK", now)
        if (!syncResult.success) {
            ScheduleManager.scheduleMorningProbe(applicationContext, app.preferences.current(), now)
            return Result.retry()
        }
        HourlySyncWorker.evaluateMorningWakeAndNotify(
            context = applicationContext,
            app = app,
            overnightSleeps = syncResult.todayOvernightSleeps,
            now = now
        )
        return Result.success()
    }
}
