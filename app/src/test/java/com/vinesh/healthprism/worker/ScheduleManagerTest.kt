package com.vinesh.healthprism.worker

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleManagerTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun eveningTriggerSchedulesTodayWhenBeforeTargetAndTomorrowWhenPast() {
        val before = ZonedDateTime.of(2026, 12, 10, 18, 0, 0, 0, zone)
        val trig1 = Instant.ofEpochMilli(ScheduleManager.computeNextEveningTriggerMillis(before, 22 * 60)).atZone(zone)
        assertEquals(ZonedDateTime.of(2026, 12, 10, 22, 0, 0, 0, zone), trig1)

        val after = ZonedDateTime.of(2026, 12, 10, 22, 5, 0, 0, zone)
        val trig2 = Instant.ofEpochMilli(ScheduleManager.computeNextEveningTriggerMillis(after, 22 * 60)).atZone(zone)
        assertEquals(ZonedDateTime.of(2026, 12, 11, 22, 0, 0, 0, zone), trig2)
    }

    @Test
    fun morningProbeChainsInsideWindowAndRollsToTomorrowOnceSentOrPastWindow() {
        val inside = ZonedDateTime.of(2026, 12, 10, 7, 10, 0, 0, zone)
        val nextInside = Instant.ofEpochMilli(
            ScheduleManager.computeNextMorningProbeMillis(inside, 300, 690, alreadySentToday = false, probeIntervalMinutes = 20)
        ).atZone(zone)
        assertEquals(ZonedDateTime.of(2026, 12, 10, 7, 30, 0, 0, zone), nextInside)

        val nextAfterSent = Instant.ofEpochMilli(
            ScheduleManager.computeNextMorningProbeMillis(inside, 300, 690, alreadySentToday = true, probeIntervalMinutes = 20)
        ).atZone(zone)
        assertEquals(ZonedDateTime.of(2026, 12, 11, 5, 0, 0, 0, zone), nextAfterSent)

        val pastWindow = ZonedDateTime.of(2026, 12, 10, 12, 0, 0, 0, zone)
        val nextTomorrow = Instant.ofEpochMilli(
            ScheduleManager.computeNextMorningProbeMillis(pastWindow, 300, 690, alreadySentToday = false, probeIntervalMinutes = 20)
        ).atZone(zone)
        assertEquals(ZonedDateTime.of(2026, 12, 11, 5, 0, 0, 0, zone), nextTomorrow)
    }
}
