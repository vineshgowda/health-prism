package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SourceBucket
import com.vinesh.healthprism.domain.model.TimeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AggregationEngineTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun crossMidnightSleepAttributesToWakeUpDateAndExcludesShortDaytimeNap() {
        val start = ZonedDateTime.of(2026, 12, 9, 23, 30, 0, 0, zone)
        val end = ZonedDateTime.of(2026, 12, 10, 6, 50, 0, 0, zone)
        assertEquals(LocalDate.of(2026, 12, 10), AggregationEngine.attributeSleepDate(end))
        assertTrue(AggregationEngine.isOvernightSleep(start.toInstant(), end.toInstant(), zone))

        val napStart = ZonedDateTime.of(2026, 12, 10, 14, 0, 0, 0, zone)
        val napEnd = ZonedDateTime.of(2026, 12, 10, 14, 45, 0, 0, zone)
        assertFalse(AggregationEngine.isOvernightSleep(napStart.toInstant(), napEnd.toInstant(), zone))
    }

    @Test
    fun dateRangeForDayWeekAndMonthMatchesSpec() {
        val anchor = LocalDate.of(2026, 12, 10)
        assertEquals(anchor to anchor, AggregationEngine.dateRangeFor(anchor, TimeRange.DAY))
        assertEquals(
            LocalDate.of(2026, 12, 4) to anchor,
            AggregationEngine.dateRangeFor(anchor, TimeRange.WEEK)
        )
        assertEquals(
            LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 31),
            AggregationEngine.dateRangeFor(anchor, TimeRange.MONTH)
        )
    }

    @Test
    fun weekAggregationComputesAdditiveTotalAndAverageAndSparkline() {
        val start = LocalDate.of(2026, 12, 4)
        val end = LocalDate.of(2026, 12, 10)
        val metrics = listOf(
            DailyMetric(start.toEpochDay(), MetricType.STEPS, SourceBucket.SAMSUNG, 8000.0),
            DailyMetric(start.plusDays(1).toEpochDay(), MetricType.STEPS, SourceBucket.SAMSUNG, 10000.0),
            DailyMetric(start.toEpochDay(), MetricType.STEPS, SourceBucket.GOOGLE, 7600.0),
            DailyMetric(start.plusDays(1).toEpochDay(), MetricType.STEPS, SourceBucket.GOOGLE, 9400.0),
            // OTHER bucket must be ignored in 2-column comparison
            DailyMetric(start.toEpochDay(), MetricType.STEPS, SourceBucket.OTHER, 99999.0)
        )

        val cards = AggregationEngine.buildComparisons(
            metrics = metrics,
            enabledMetrics = setOf(MetricType.STEPS),
            rangeStart = start,
            rangeEnd = end,
            range = TimeRange.WEEK
        )
        assertEquals(1, cards.size)
        val card = cards.first()
        assertEquals(9000.0, card.samsung!!.primary, 0.01)
        assertEquals(18000.0, card.samsung!!.total!!, 0.01)
        assertEquals(2, card.samsung!!.daysTracked)
        assertEquals(8500.0, card.google!!.primary, 0.01)
        assertEquals(17000.0, card.google!!.total!!, 0.01)
        assertEquals(7, card.sparkline.size)
        assertFalse(card.hasSourceDisagreement)
    }

    @Test
    fun partialSourceSyncRendersPresentSideAndNullMissingSideWithoutDelta() {
        val day = LocalDate.of(2026, 12, 10)
        val metrics = listOf(
            DailyMetric(day.toEpochDay(), MetricType.HRV, SourceBucket.SAMSUNG, 52.0)
        )

        val cards = AggregationEngine.buildComparisons(
            metrics = metrics,
            enabledMetrics = setOf(MetricType.HRV),
            rangeStart = day,
            rangeEnd = day,
            range = TimeRange.DAY
        )
        val card = cards.first()
        assertNotNull(card.samsung)
        assertEquals(52.0, card.samsung!!.primary, 0.01)
        assertNull(card.google)
        assertNull(card.deltaLabel)
        assertFalse(card.hasSourceDisagreement)
    }

    @Test
    fun sourceDisagreementTriggersWhenDivergenceExceedsThreshold() {
        val day = LocalDate.of(2026, 12, 10)
        val metrics = listOf(
            DailyMetric(day.toEpochDay(), MetricType.STEPS, SourceBucket.SAMSUNG, 10000.0),
            DailyMetric(day.toEpochDay(), MetricType.STEPS, SourceBucket.GOOGLE, 7500.0),
            DailyMetric(day.toEpochDay(), MetricType.RESTING_HR, SourceBucket.SAMSUNG, 68.0),
            DailyMetric(day.toEpochDay(), MetricType.RESTING_HR, SourceBucket.GOOGLE, 57.0)
        )

        val cards = AggregationEngine.buildComparisons(
            metrics = metrics,
            enabledMetrics = setOf(MetricType.STEPS, MetricType.RESTING_HR),
            rangeStart = day,
            rangeEnd = day,
            range = TimeRange.DAY
        )
        assertTrue(cards.first { it.metricType == MetricType.STEPS }.hasSourceDisagreement)
        assertTrue(cards.first { it.metricType == MetricType.RESTING_HR }.hasSourceDisagreement)
    }

    @Test
    fun dayViewComputesTrailingFiveDayBaselineExcludingToday() {
        val today = LocalDate.of(2026, 12, 10)
        val metrics = listOf(
            DailyMetric(today.minusDays(5).toEpochDay(), MetricType.RESTING_HR, SourceBucket.GOOGLE, 60.0),
            DailyMetric(today.minusDays(4).toEpochDay(), MetricType.RESTING_HR, SourceBucket.GOOGLE, 62.0),
            DailyMetric(today.minusDays(3).toEpochDay(), MetricType.RESTING_HR, SourceBucket.GOOGLE, 58.0),
            DailyMetric(today.minusDays(2).toEpochDay(), MetricType.RESTING_HR, SourceBucket.GOOGLE, 60.0),
            DailyMetric(today.minusDays(1).toEpochDay(), MetricType.RESTING_HR, SourceBucket.GOOGLE, 60.0),
            DailyMetric(today.toEpochDay(), MetricType.RESTING_HR, SourceBucket.GOOGLE, 68.0),
            // Workouts should not show a 5d baseline average
            DailyMetric(today.minusDays(1).toEpochDay(), MetricType.WORKOUTS, SourceBucket.GOOGLE, 30.0),
            DailyMetric(today.toEpochDay(), MetricType.WORKOUTS, SourceBucket.GOOGLE, 45.0)
        )

        val cards = AggregationEngine.buildComparisons(
            metrics = metrics,
            enabledMetrics = setOf(MetricType.RESTING_HR, MetricType.WORKOUTS),
            rangeStart = today,
            rangeEnd = today,
            range = TimeRange.DAY
        )
        val rhrCard = cards.first { it.metricType == MetricType.RESTING_HR }
        assertEquals(68.0, rhrCard.google!!.primary, 0.01)
        assertEquals(60.0, rhrCard.google!!.fiveDayBaseline!!, 0.01)

        val workoutCard = cards.first { it.metricType == MetricType.WORKOUTS }
        assertNull(workoutCard.google!!.fiveDayBaseline)
    }
}
