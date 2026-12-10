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
import com.vinesh.healthprism.domain.AggregationEngine
import com.vinesh.healthprism.domain.model.TimeRange
import java.time.ZonedDateTime

class EveningPingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val req = OneTimeWorkRequestBuilder<EveningPingWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "health_prism_evening_ping",
            ExistingWorkPolicy.REPLACE,
            req
        )
    }
}

class EveningPingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? HealthPrismApp ?: return Result.failure()
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val todayEpoch = today.toEpochDay()

        val prefs = app.preferences.current()
        if (prefs.eveningPingEnabled && prefs.lastEveningPingEpochDay != todayEpoch) {
            app.syncCoordinator.syncRecent("EVENING_PING", now)
            val todayMetrics = app.database.dao().getMetricsInRange(todayEpoch, todayEpoch).mapNotNull { it.toDomain() }
            val anomalies = app.database.dao().getAnomaliesForDay(todayEpoch).mapNotNull { it.toDomain() }
            val cards = AggregationEngine.buildComparisons(
                metrics = todayMetrics,
                enabledMetrics = prefs.dashboardMetrics,
                rangeStart = today,
                rangeEnd = today,
                range = TimeRange.DAY,
                anomalies = anomalies
            )
            val content = PingNotificationBuilder.buildEveningContent(cards, anomalies)
            PingNotificationBuilder.postEveningPing(applicationContext, content)
            app.preferences.markEveningPingSent(todayEpoch)
        }

        ScheduleManager.scheduleEveningPing(applicationContext, app.preferences.current(), now.plusMinutes(1))
        return Result.success()
    }
}
