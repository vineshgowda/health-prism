package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.SourceBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WakeUpEvaluatorTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun skipsWhenAlreadySentToday() {
        val now = ZonedDateTime.of(2026, 12, 10, 7, 30, 0, 0, zone)
        val decision = WakeUpEvaluator.evaluate(
            now = now,
            lastMorningPingEpochDay = now.toLocalDate().toEpochDay(),
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = null,
            todayOvernightSleeps = listOf(
                SleepSyncSignal(SourceBucket.SAMSUNG, now.minusMinutes(10).toInstant().toEpochMilli(), 420),
                SleepSyncSignal(SourceBucket.GOOGLE, now.minusMinutes(12).toInstant().toEpochMilli(), 415)
            ),
            hasAnyOvernightVitals = true
        )
        assertEquals(WakeDecisionType.SKIP_ALREADY_SENT, decision.type)
    }

    @Test
    fun skipsOutsideMorningWindow() {
        val afternoon = ZonedDateTime.of(2026, 12, 10, 14, 0, 0, 0, zone)
        val decision = WakeUpEvaluator.evaluate(
            now = afternoon,
            lastMorningPingEpochDay = null,
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = null,
            todayOvernightSleeps = emptyList(),
            hasAnyOvernightVitals = true
        )
        assertEquals(WakeDecisionType.SKIP_OUTSIDE_WINDOW, decision.type)
    }

    @Test
    fun firesImmediatelyWhenBothSourcesSyncedOvernightSleep() {
        val now = ZonedDateTime.of(2026, 12, 10, 7, 15, 0, 0, zone)
        val decision = WakeUpEvaluator.evaluate(
            now = now,
            lastMorningPingEpochDay = null,
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = null,
            todayOvernightSleeps = listOf(
                SleepSyncSignal(SourceBucket.SAMSUNG, now.minusMinutes(5).toInstant().toEpochMilli(), 430),
                SleepSyncSignal(SourceBucket.GOOGLE, now.minusMinutes(8).toInstant().toEpochMilli(), 420)
            ),
            hasAnyOvernightVitals = true
        )
        assertEquals(WakeDecisionType.FIRE_NOW, decision.type)
    }

    @Test
    fun waitsBufferWhenOnlyOneSourceSyncedThenFiresAfterBuffer() {
        val wakeEnd = ZonedDateTime.of(2026, 12, 10, 7, 0, 0, 0, zone)
        val fiveMinLater = wakeEnd.plusMinutes(5)

        val waitDecision = WakeUpEvaluator.evaluate(
            now = fiveMinLater,
            lastMorningPingEpochDay = null,
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = null,
            todayOvernightSleeps = listOf(
                SleepSyncSignal(SourceBucket.SAMSUNG, wakeEnd.toInstant().toEpochMilli(), 420)
            ),
            hasAnyOvernightVitals = true
        )
        assertEquals(WakeDecisionType.WAIT_FOR_SECOND_SOURCE, waitDecision.type)
        assertNotNull(waitDecision.firstWakeDetectedAtMs)

        val afterBuffer = fiveMinLater.plusMinutes(21)
        val fireDecision = WakeUpEvaluator.evaluate(
            now = afterBuffer,
            lastMorningPingEpochDay = null,
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = waitDecision.firstWakeDetectedAtMs,
            todayOvernightSleeps = listOf(
                SleepSyncSignal(SourceBucket.SAMSUNG, wakeEnd.toInstant().toEpochMilli(), 420)
            ),
            hasAnyOvernightVitals = true
        )
        assertEquals(WakeDecisionType.FIRE_NOW, fireDecision.type)
    }

    @Test
    fun ignoresShortNapsUnderThreeHours() {
        val now = ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, zone)
        val decision = WakeUpEvaluator.evaluate(
            now = now,
            lastMorningPingEpochDay = null,
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = null,
            todayOvernightSleeps = listOf(
                SleepSyncSignal(SourceBucket.SAMSUNG, now.minusMinutes(30).toInstant().toEpochMilli(), 45)
            ),
            hasAnyOvernightVitals = true
        )
        assertEquals(WakeDecisionType.WAIT_NO_SLEEP_YET, decision.type)
    }

    @Test
    fun fallbackFiresOnlyWhenOvernightVitalsExist() {
        val atFallback = ZonedDateTime.of(2026, 12, 10, 9, 35, 0, 0, zone)

        val withVitals = WakeUpEvaluator.evaluate(
            now = atFallback,
            lastMorningPingEpochDay = null,
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = null,
            todayOvernightSleeps = emptyList(),
            hasAnyOvernightVitals = true
        )
        assertEquals(WakeDecisionType.FIRE_NOW, withVitals.type)

        val withoutVitals = WakeUpEvaluator.evaluate(
            now = atFallback,
            lastMorningPingEpochDay = null,
            windowStartMinutes = 300,
            windowEndMinutes = 690,
            syncWaitMinutes = 20,
            fallbackMinutes = 570,
            firstWakeDetectedAtMs = null,
            todayOvernightSleeps = emptyList(),
            hasAnyOvernightVitals = false
        )
        assertEquals(WakeDecisionType.SKIP_NO_OVERNIGHT_DATA, withoutVitals.type)
    }

    @Test
    fun shortNapSleepRowAloneDoesNotCountAsFallbackOvernightVitals() {
        val napOnly = listOf(
            com.vinesh.healthprism.domain.model.DailyMetric(20797L, com.vinesh.healthprism.domain.model.MetricType.SLEEP, SourceBucket.SAMSUNG, 45.0)
        )
        assertEquals(false, WakeUpEvaluator.hasNonSleepOvernightVitals(napOnly))

        val withHrv = napOnly + com.vinesh.healthprism.domain.model.DailyMetric(20797L, com.vinesh.healthprism.domain.model.MetricType.HRV, SourceBucket.SAMSUNG, 54.0)
        assertEquals(true, WakeUpEvaluator.hasNonSleepOvernightVitals(withHrv))
    }
}
