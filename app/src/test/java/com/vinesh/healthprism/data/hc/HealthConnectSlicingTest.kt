package com.vinesh.healthprism.data.hc

import com.vinesh.healthprism.domain.model.SourceBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class HealthConnectSlicingTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun sleepingHrDoesNotLeakIntoDaytimeHrBeforeWakeUp() {
        val sleepEnd = ZonedDateTime.of(2026, 12, 10, 7, 15, 0, 0, zone).toInstant()
        val sleepingSamples = listOf(
            ZonedDateTime.of(2026, 12, 10, 2, 0, 0, 0, zone).toInstant() to 50.0,
            ZonedDateTime.of(2026, 12, 10, 4, 30, 0, 0, zone).toInstant() to 48.0,
            ZonedDateTime.of(2026, 12, 10, 6, 45, 0, 0, zone).toInstant() to 52.0
        )

        val daytime = HealthConnectSlicing.selectDaytimeHeartRate(sleepingSamples, sleepEnd, zone)
        assertTrue("Sleeping HR samples must not leak into DAYTIME_HR", daytime.isEmpty())

        val wakeSample = ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, zone).toInstant() to 74.0
        val mixed = HealthConnectSlicing.selectDaytimeHeartRate(sleepingSamples + wakeSample, sleepEnd, zone)
        assertEquals(listOf(74.0), mixed.map { it.second })
    }

    @Test
    fun preMidnightOvernightVitalsAttributeToWakeUpDay() {
        val wakeDay = LocalDate.of(2026, 12, 10).toEpochDay()
        val sleepStart = ZonedDateTime.of(2026, 12, 9, 23, 30, 0, 0, zone).toInstant()
        val sleepEnd = ZonedDateTime.of(2026, 12, 10, 6, 50, 0, 0, zone).toInstant()
        val windows = mapOf((wakeDay to SourceBucket.SAMSUNG) to (sleepStart to sleepEnd))

        val preMidnightSample = ZonedDateTime.of(2026, 12, 9, 23, 45, 0, 0, zone).toInstant()
        val attributed = HealthConnectSlicing.attributeOvernightVitalDay(
            sampleTime = preMidnightSample,
            source = SourceBucket.SAMSUNG,
            sleepWindows = windows,
            zoneId = zone
        )
        assertEquals(wakeDay, attributed)
    }
}
