package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.AnomalyReasonType
import com.vinesh.healthprism.domain.model.AnomalySeverity
import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SensitivityLevel
import com.vinesh.healthprism.domain.model.SourceBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnomalyDetectorTest {

    private val today = 20797L

    @Test
    fun detectsClinicalThresholdsEvenWithoutHistory() {
        val metrics = listOf(
            DailyMetric(today, MetricType.SPO2, SourceBucket.GOOGLE, 89.0),
            DailyMetric(today, MetricType.RESTING_HR, SourceBucket.SAMSUNG, 94.0),
            DailyMetric(today, MetricType.SKIN_TEMP, SourceBucket.SAMSUNG, 1.3),
            DailyMetric(today, MetricType.BLOOD_PRESSURE, SourceBucket.SAMSUNG, 148.0, secondaryValue = 96.0),
            DailyMetric(today, MetricType.SLEEP, SourceBucket.GOOGLE, 270.0) // 4h 30m < 5h
        )

        val alerts = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = metrics,
            historyProvider = { _, _ -> emptyList() },
            sensitivity = SensitivityLevel.STANDARD
        )

        assertEquals(AnomalySeverity.CRITICAL, alerts.first { it.metricType == MetricType.SPO2 }.severity)
        assertEquals(AnomalySeverity.WARNING, alerts.first { it.metricType == MetricType.RESTING_HR }.severity)
        assertEquals(AnomalySeverity.CRITICAL, alerts.first { it.metricType == MetricType.SKIN_TEMP }.severity)
        assertEquals(AnomalySeverity.CRITICAL, alerts.first { it.metricType == MetricType.BLOOD_PRESSURE }.severity)
        assertEquals(AnomalySeverity.WARNING, alerts.first { it.metricType == MetricType.SLEEP }.severity)
        assertTrue(alerts.all { it.reasonType == AnomalyReasonType.CLINICAL })
    }

    @Test
    fun zeroVarianceBaselineDoesNotDivideByZeroOrFalseAlarm() {
        val thirtyIdenticalSpo2 = List(30) { 97.0 }
        // Tiny sub-floor dip (96.5 vs 97.0 -> 0.5% < 2% practical floor) must NOT alert
        val mildDip = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = listOf(DailyMetric(today, MetricType.SPO2, SourceBucket.SAMSUNG, 96.5)),
            historyProvider = { _, _ -> thirtyIdenticalSpo2 },
            sensitivity = SensitivityLevel.SENSITIVE
        )
        assertTrue(mildDip.isEmpty())

        // Meaningful drop (94.5 vs 97.0 -> 2.5% >= 2% floor) MUST alert via baseline drift
        val bigDip = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = listOf(DailyMetric(today, MetricType.SPO2, SourceBucket.SAMSUNG, 94.5)),
            historyProvider = { _, _ -> thirtyIdenticalSpo2 },
            sensitivity = SensitivityLevel.STANDARD
        )
        assertEquals(1, bigDip.size)
        assertEquals(AnomalyReasonType.BASELINE_DRIFT, bigDip.first().reasonType)
    }

    @Test
    fun directionalRulesIgnoreHealthyUpwardOutliersAndFlagAdverseDrops() {
        val hrvHistory = listOf(58.0, 60.0, 62.0, 59.0, 61.0, 60.0, 59.0, 61.0, 60.0, 60.0)
        val sleepHistory = listOf(420.0, 430.0, 440.0, 425.0, 435.0, 430.0, 428.0, 432.0)

        // Healthy upward HRV & long weekend sleep must NOT trigger warnings
        val healthy = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = listOf(
                DailyMetric(today, MetricType.HRV, SourceBucket.SAMSUNG, 85.0),
                DailyMetric(today, MetricType.SLEEP, SourceBucket.GOOGLE, 570.0)
            ),
            historyProvider = { type, _ ->
                if (type == MetricType.HRV) hrvHistory else sleepHistory
            },
            sensitivity = SensitivityLevel.STANDARD
        )
        assertTrue(healthy.isEmpty())

        // Adverse HRV drop (-30%) and short sleep (-105 min) MUST trigger warnings
        val adverse = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = listOf(
                DailyMetric(today, MetricType.HRV, SourceBucket.SAMSUNG, 42.0),
                DailyMetric(today, MetricType.SLEEP, SourceBucket.GOOGLE, 325.0)
            ),
            historyProvider = { type, _ ->
                if (type == MetricType.HRV) hrvHistory else sleepHistory
            },
            sensitivity = SensitivityLevel.STANDARD
        )
        assertEquals(2, adverse.size)
        assertTrue(adverse.all { it.reasonType == AnomalyReasonType.BASELINE_DRIFT })
    }

    @Test
    fun cumulativeActivityMetricsAndOtherSourceNeverEmitAnomalies() {
        val stepHistory = List(20) { 10000.0 }
        val metrics = listOf(
            DailyMetric(today, MetricType.STEPS, SourceBucket.SAMSUNG, 120.0),
            DailyMetric(today, MetricType.ACTIVE_CALORIES, SourceBucket.GOOGLE, 10.0),
            DailyMetric(today, MetricType.WORKOUTS, SourceBucket.SAMSUNG, 0.0),
            DailyMetric(today, MetricType.SPO2, SourceBucket.OTHER, 82.0)
        )

        val alerts = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = metrics,
            historyProvider = { _, _ -> stepHistory },
            sensitivity = SensitivityLevel.SENSITIVE
        )
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun sensitivityControlsBaselineThreshold() {
        // Mean = 60.0, stdDev ~ 2.83; value = 65.5 -> +5.5 bpm (>= 5 bpm floor), z = 1.94
        val rhrHistory = listOf(56.0, 58.0, 60.0, 62.0, 64.0, 56.0, 58.0, 60.0, 62.0, 64.0)
        val todayMetric = listOf(DailyMetric(today, MetricType.RESTING_HR, SourceBucket.SAMSUNG, 65.5))

        val sensitive = AnomalyDetector.detectForDay(today, todayMetric, { _, _ -> rhrHistory }, SensitivityLevel.SENSITIVE)
        val relaxed = AnomalyDetector.detectForDay(today, todayMetric, { _, _ -> rhrHistory }, SensitivityLevel.RELAXED)

        assertEquals(1, sensitive.size)
        assertTrue(relaxed.isEmpty())
    }

    @Test
    fun detectsDiastolicBloodPressureBaselineDrift() {
        val sysHistory = List(10) { 118.0 }
        val diaHistory = List(10) { 74.0 }
        // Systolic normal (120), Diastolic elevated (+10 mmHg >= +8 mmHg floor, still below 85 clinical bound -> 84)
        val todayBp = listOf(DailyMetric(today, MetricType.BLOOD_PRESSURE, SourceBucket.SAMSUNG, 120.0, secondaryValue = 84.0))

        val alerts = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = todayBp,
            historyProvider = { _, _ -> sysHistory },
            secondaryHistoryProvider = { _, _ -> diaHistory },
            sensitivity = SensitivityLevel.STANDARD
        )
        assertEquals(1, alerts.size)
        assertEquals(AnomalyReasonType.BASELINE_DRIFT, alerts.first().reasonType)
        assertTrue(alerts.first().detail.contains("dia"))
    }

    @Test
    fun detectsBloodGlucoseAndBodyTemperatureClinicalBounds() {
        val metrics = listOf(
            DailyMetric(today, MetricType.BLOOD_GLUCOSE, SourceBucket.SAMSUNG, 62.0),
            DailyMetric(today, MetricType.BODY_TEMPERATURE, SourceBucket.GOOGLE, 38.4)
        )
        val alerts = AnomalyDetector.detectForDay(
            epochDay = today,
            todayMetrics = metrics,
            historyProvider = { _, _ -> emptyList() },
            sensitivity = SensitivityLevel.STANDARD
        )
        assertEquals(2, alerts.size)
        assertEquals(AnomalySeverity.CRITICAL, alerts.first { it.metricType == MetricType.BLOOD_GLUCOSE }.severity)
        assertEquals(AnomalySeverity.WARNING, alerts.first { it.metricType == MetricType.BODY_TEMPERATURE }.severity)
    }
}
