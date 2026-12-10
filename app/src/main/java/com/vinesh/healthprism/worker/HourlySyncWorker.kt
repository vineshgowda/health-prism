package com.vinesh.healthprism.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.vinesh.healthprism.HealthPrismApp
import com.vinesh.healthprism.domain.AggregationEngine
import com.vinesh.healthprism.domain.WakeDecisionType
import com.vinesh.healthprism.domain.WakeUpEvaluator
import com.vinesh.healthprism.domain.model.TimeRange
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZonedDateTime

class HourlySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? HealthPrismApp ?: return Result.failure()
        val now = ZonedDateTime.now()
        val syncResult = app.syncCoordinator.syncRecent("HOURLY", now)

        val prefs = app.preferences.current()
        if (prefs.morningPingEnabled && syncResult.success) {
            evaluateMorningWakeAndNotify(applicationContext, app, syncResult.todayOvernightSleeps, now)
        }
        return if (syncResult.success) Result.success() else Result.retry()
    }

    companion object {
        private val morningEvalMutex = Mutex()

        suspend fun evaluateMorningWakeAndNotify(
            context: Context,
            app: HealthPrismApp,
            overnightSleeps: List<com.vinesh.healthprism.domain.SleepSyncSignal>,
            now: ZonedDateTime
        ) = morningEvalMutex.withLock {
            val prefs = app.preferences.current()
            if (!prefs.morningPingEnabled) return@withLock

            val today = now.toLocalDate()
            val todayEpoch = today.toEpochDay()
            val todayMetrics = app.database.dao().getMetricsInRange(todayEpoch, todayEpoch).mapNotNull { it.toDomain() }
            val hasOvernightVitals = WakeUpEvaluator.hasNonSleepOvernightVitals(todayMetrics)

            val firstWakeMs = if (prefs.firstWakeDetectedEpochDay == todayEpoch) prefs.firstWakeDetectedAtMs else null
            val decision = WakeUpEvaluator.evaluate(
                now = now,
                lastMorningPingEpochDay = prefs.lastMorningPingEpochDay,
                windowStartMinutes = prefs.morningWindowStartMinutes,
                windowEndMinutes = prefs.morningWindowEndMinutes,
                syncWaitMinutes = prefs.morningSyncWaitMinutes,
                fallbackMinutes = prefs.morningFallbackMinutes,
                firstWakeDetectedAtMs = firstWakeMs,
                todayOvernightSleeps = overnightSleeps,
                hasAnyOvernightVitals = hasOvernightVitals
            )

            when (decision.type) {
                WakeDecisionType.FIRE_NOW -> {
                    val anomalies = app.database.dao().getAnomaliesForDay(todayEpoch).mapNotNull { it.toDomain() }
                    val cards = AggregationEngine.buildComparisons(
                        metrics = todayMetrics,
                        enabledMetrics = prefs.dashboardMetrics,
                        rangeStart = today,
                        rangeEnd = today,
                        range = TimeRange.DAY,
                        anomalies = anomalies
                    )
                    val content = PingNotificationBuilder.buildMorningContent(cards, anomalies)
                    PingNotificationBuilder.postMorningPing(context, content)
                    app.preferences.markMorningPingSent(todayEpoch)
                }
                WakeDecisionType.WAIT_FOR_SECOND_SOURCE -> {
                    val ts = decision.firstWakeDetectedAtMs
                    if (ts != null && firstWakeMs == null) {
                        app.preferences.setFirstWakeDetected(todayEpoch, ts)
                    }
                }
                else -> Unit
            }

            ScheduleManager.scheduleMorningProbe(context, app.preferences.current(), now)
        }
    }
}
