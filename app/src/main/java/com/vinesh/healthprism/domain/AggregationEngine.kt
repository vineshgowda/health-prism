package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.MetricComparisonCard
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SourceBucket
import com.vinesh.healthprism.domain.model.SourceValueSummary
import com.vinesh.healthprism.domain.model.SparklinePoint
import com.vinesh.healthprism.domain.model.TimeRange
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.max

object AggregationEngine {

    private const val OVERNIGHT_MIN_MINUTES = 180L
    private const val NAP_MAX_MINUTES = 90L
    private const val NAP_WINDOW_START_MIN = 11 * 60 + 30
    private const val NAP_WINDOW_END_MIN = 22 * 60

    fun dateRangeFor(anchorDate: LocalDate, range: TimeRange): Pair<LocalDate, LocalDate> = when (range) {
        TimeRange.DAY -> anchorDate to anchorDate
        TimeRange.WEEK -> anchorDate.minusDays(6) to anchorDate
        TimeRange.MONTH -> anchorDate.withDayOfMonth(1) to anchorDate.withDayOfMonth(anchorDate.lengthOfMonth())
    }

    fun attributeSleepDate(sleepEnd: ZonedDateTime): LocalDate = sleepEnd.toLocalDate()

    fun isOvernightSleep(start: Instant, end: Instant, zoneId: ZoneId): Boolean {
        val durationMinutes = Duration.between(start, end).toMinutes()
        if (durationMinutes < OVERNIGHT_MIN_MINUTES) return false
        val endZoned = end.atZone(zoneId)
        val endMinOfDay = endZoned.hour * 60 + endZoned.minute
        if (durationMinutes < NAP_MAX_MINUTES && endMinOfDay in NAP_WINDOW_START_MIN..NAP_WINDOW_END_MIN) {
            return false
        }
        return true
    }

    private val FIVE_DAY_BASELINE_EXCLUDED = setOf(
        MetricType.WORKOUTS,
        MetricType.VO2_MAX,
        MetricType.BODY_TEMPERATURE
    )

    fun buildComparisons(
        metrics: List<DailyMetric>,
        enabledMetrics: Set<MetricType>,
        rangeStart: LocalDate,
        rangeEnd: LocalDate,
        range: TimeRange,
        anomalies: List<AnomalyAlert> = emptyList()
    ): List<MetricComparisonCard> {
        val startDay = rangeStart.toEpochDay()
        val endDay = rangeEnd.toEpochDay()
        val baselineStartDay = startDay - 5L
        val baselineEndDay = startDay - 1L

        val validSources = metrics.filter {
            it.source == SourceBucket.SAMSUNG || it.source == SourceBucket.GOOGLE
        }
        val filtered = validSources.filter { it.epochDay in startDay..endDay }
        val priorFiveDaysByType = if (range == TimeRange.DAY) {
            validSources
                .filter { it.epochDay in baselineStartDay..baselineEndDay }
                .groupBy { it.metricType }
        } else {
            emptyMap()
        }

        val byType = filtered.groupBy { it.metricType }
        val anomaliesByType = anomalies.groupBy { it.metricType }

        return MetricType.entries
            .filter { it in enabledMetrics }
            .map { type ->
                val rows = byType[type].orEmpty()
                val samRows = rows.filter { it.source == SourceBucket.SAMSUNG }
                val gooRows = rows.filter { it.source == SourceBucket.GOOGLE }

                val priorRows = if (range == TimeRange.DAY && type !in FIVE_DAY_BASELINE_EXCLUDED) {
                    priorFiveDaysByType[type].orEmpty()
                } else {
                    emptyList()
                }
                val samBaseline = priorRows
                    .filter { it.source == SourceBucket.SAMSUNG }
                    .map { it.primaryValue }
                    .takeIf { it.isNotEmpty() }
                    ?.average()
                val gooBaseline = priorRows
                    .filter { it.source == SourceBucket.GOOGLE }
                    .map { it.primaryValue }
                    .takeIf { it.isNotEmpty() }
                    ?.average()

                val samSummary = summarizeSource(type, samRows, range, samBaseline)
                val gooSummary = summarizeSource(type, gooRows, range, gooBaseline)

                val (deltaLabel, disagreement) = if (samSummary != null && gooSummary != null) {
                    val diff = samSummary.primary - gooSummary.primary
                    type.formatDelta(diff) to isSignificantDisagreement(type, samSummary.primary, gooSummary.primary)
                } else {
                    null to false
                }

                val sparkline = if (range == TimeRange.DAY) {
                    emptyList()
                } else {
                    val samByDay = samRows.associateBy { it.epochDay }
                    val gooByDay = gooRows.associateBy { it.epochDay }
                    (startDay..endDay).map { day ->
                        SparklinePoint(
                            epochDay = day,
                            samsungValue = samByDay[day]?.primaryValue,
                            googleValue = gooByDay[day]?.primaryValue
                        )
                    }
                }

                MetricComparisonCard(
                    metricType = type,
                    samsung = samSummary,
                    google = gooSummary,
                    deltaLabel = deltaLabel,
                    hasSourceDisagreement = disagreement,
                    anomalies = anomaliesByType[type].orEmpty(),
                    sparkline = sparkline
                )
            }
    }

    private fun summarizeSource(
        type: MetricType,
        rows: List<DailyMetric>,
        range: TimeRange,
        fiveDayBaseline: Double?
    ): SourceValueSummary? {
        if (rows.isEmpty()) return null
        val sorted = rows.sortedBy { it.epochDay }
        val values = sorted.map { it.primaryValue }
        val avg = values.average()
        val total = if (type.isAdditive) values.sum() else null
        val secondaryValues = sorted.mapNotNull { it.secondaryValue }
        val secondary = when {
            secondaryValues.isEmpty() -> null
            type == MetricType.WORKOUTS -> secondaryValues.sum()
            else -> secondaryValues.average()
        }
        val minVal = sorted.mapNotNull { it.minValue ?: it.primaryValue }.minOrNull()
        val maxVal = sorted.mapNotNull { it.maxValue ?: it.primaryValue }.maxOrNull()
        val metadata = if (range == TimeRange.DAY) sorted.last().metadataJson else null

        return SourceValueSummary(
            primary = avg,
            secondary = secondary,
            total = total,
            min = minVal,
            max = maxVal,
            daysTracked = sorted.map { it.epochDay }.distinct().size,
            metadataJson = metadata,
            fiveDayBaseline = fiveDayBaseline
        )
    }

    private fun isSignificantDisagreement(type: MetricType, sam: Double, goo: Double): Boolean {
        val diff = abs(sam - goo)
        val denom = max(abs(sam), abs(goo)).coerceAtLeast(1.0)
        val pct = diff / denom
        return when (type) {
            MetricType.STEPS -> pct > 0.15 && diff >= 800.0
            MetricType.ACTIVE_CALORIES -> pct > 0.15 && diff >= 80.0
            MetricType.DISTANCE -> pct > 0.15 && diff >= 0.5
            MetricType.WORKOUTS -> pct > 0.25 && diff >= 15.0
            MetricType.SLEEP -> diff > 45.0
            MetricType.RESTING_HR -> diff > 8.0
            MetricType.DAYTIME_HR -> diff > 10.0
            MetricType.HRV -> diff > 15.0
            MetricType.SPO2 -> diff > 3.0
            MetricType.SKIN_TEMP, MetricType.BODY_TEMPERATURE -> diff > 0.6
            MetricType.RESPIRATORY_RATE -> diff > 3.0
            MetricType.VO2_MAX -> diff > 4.0
            MetricType.FLOORS_CLIMBED -> diff > 4.0
        }
    }
}
