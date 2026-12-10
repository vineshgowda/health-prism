package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.SourceBucket
import java.time.ZonedDateTime
import kotlin.math.max

data class SleepSyncSignal(
    val source: SourceBucket,
    val endTimeMs: Long,
    val durationMinutes: Long
)

enum class WakeDecisionType {
    FIRE_NOW,
    WAIT_FOR_SECOND_SOURCE,
    SKIP_ALREADY_SENT,
    SKIP_OUTSIDE_WINDOW,
    WAIT_NO_SLEEP_YET,
    SKIP_NO_OVERNIGHT_DATA
}

data class WakeDecision(
    val type: WakeDecisionType,
    val firstWakeDetectedAtMs: Long? = null,
    val reason: String
)

object WakeUpEvaluator {

    private const val MIN_OVERNIGHT_SLEEP_MINUTES = 180L

    /**
     * Spec §5.4: Fallback overnight vitals exclude SLEEP so a short daytime/morning nap
     * cannot falsely trigger a Morning Wake-Up Ping at fallback time.
     */
    fun hasNonSleepOvernightVitals(todayMetrics: List<com.vinesh.healthprism.domain.model.DailyMetric>): Boolean =
        todayMetrics.any {
            it.metricType.context == com.vinesh.healthprism.domain.model.MetricContext.MORNING &&
                it.metricType != com.vinesh.healthprism.domain.model.MetricType.SLEEP &&
                (it.source == SourceBucket.SAMSUNG || it.source == SourceBucket.GOOGLE)
        }

    fun evaluate(
        now: ZonedDateTime,
        lastMorningPingEpochDay: Long?,
        windowStartMinutes: Int,
        windowEndMinutes: Int,
        syncWaitMinutes: Int,
        fallbackMinutes: Int,
        firstWakeDetectedAtMs: Long?,
        todayOvernightSleeps: List<SleepSyncSignal>,
        hasAnyOvernightVitals: Boolean
    ): WakeDecision {
        val today = now.toLocalDate().toEpochDay()
        if (lastMorningPingEpochDay == today) {
            return WakeDecision(WakeDecisionType.SKIP_ALREADY_SENT, reason = "Morning ping already sent today")
        }

        val nowMinOfDay = now.hour * 60 + now.minute
        if (nowMinOfDay < windowStartMinutes || nowMinOfDay > windowEndMinutes) {
            return WakeDecision(WakeDecisionType.SKIP_OUTSIDE_WINDOW, reason = "Outside morning wake window")
        }

        val validSleeps = todayOvernightSleeps.filter {
            it.durationMinutes >= MIN_OVERNIGHT_SLEEP_MINUTES &&
                (it.source == SourceBucket.SAMSUNG || it.source == SourceBucket.GOOGLE)
        }
        val syncedSources = validSleeps.map { it.source }.toSet()

        if (SourceBucket.SAMSUNG in syncedSources && SourceBucket.GOOGLE in syncedSources) {
            return WakeDecision(
                type = WakeDecisionType.FIRE_NOW,
                reason = "Both Samsung and Google overnight sleep records synced"
            )
        }

        val nowMs = now.toInstant().toEpochMilli()
        if (validSleeps.isNotEmpty()) {
            val detectedMs = firstWakeDetectedAtMs ?: nowMs
            val latestSleepEndMs = validSleeps.maxOf { it.endTimeMs }
            val referenceMs = max(latestSleepEndMs, detectedMs)
            val waitMs = syncWaitMinutes.coerceAtLeast(0) * 60_000L

            return if (nowMs - referenceMs >= waitMs) {
                WakeDecision(
                    type = WakeDecisionType.FIRE_NOW,
                    firstWakeDetectedAtMs = detectedMs,
                    reason = "Single-source wake buffer elapsed (${syncWaitMinutes}m)"
                )
            } else {
                WakeDecision(
                    type = WakeDecisionType.WAIT_FOR_SECOND_SOURCE,
                    firstWakeDetectedAtMs = detectedMs,
                    reason = "Waiting up to ${syncWaitMinutes}m for second source to sync"
                )
            }
        }

        return if (nowMinOfDay >= fallbackMinutes) {
            if (hasAnyOvernightVitals) {
                WakeDecision(
                    type = WakeDecisionType.FIRE_NOW,
                    reason = "Fallback time reached with overnight vitals available"
                )
            } else {
                WakeDecision(
                    type = WakeDecisionType.SKIP_NO_OVERNIGHT_DATA,
                    reason = "Fallback time reached but zero overnight metrics available"
                )
            }
        } else {
            WakeDecision(
                type = WakeDecisionType.WAIT_NO_SLEEP_YET,
                reason = "No overnight sleep session ended yet"
            )
        }
    }
}
