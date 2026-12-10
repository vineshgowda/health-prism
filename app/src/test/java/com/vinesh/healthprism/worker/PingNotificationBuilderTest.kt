package com.vinesh.healthprism.worker

import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.AnomalyReasonType
import com.vinesh.healthprism.domain.model.AnomalySeverity
import com.vinesh.healthprism.domain.model.MetricComparisonCard
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SourceBucket
import com.vinesh.healthprism.domain.model.SourceValueSummary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PingNotificationBuilderTest {

    private fun sampleAllTwelveCards(): List<MetricComparisonCard> = listOf(
        card(MetricType.SLEEP, 438.0, 425.0),
        card(MetricType.HRV, 52.0, null),
        card(MetricType.RESTING_HR, 68.0, 59.0),
        card(MetricType.SPO2, 97.0, 93.0),
        card(MetricType.SKIN_TEMP, 0.2, 0.1),
        card(MetricType.RESPIRATORY_RATE, 15.0, 14.8),
        card(MetricType.STEPS, 9420.0, 9105.0),
        card(MetricType.ACTIVE_CALORIES, 610.0, 575.0),
        card(MetricType.WORKOUTS, 45.0, 40.0),
        card(MetricType.DAYTIME_HR, 72.0, 74.0),
        card(MetricType.WEIGHT_BODY_FAT, 74.2, 74.0),
        card(MetricType.BLOOD_PRESSURE, 120.0, null)
    )

    private fun card(type: MetricType, sam: Double?, goo: Double?): MetricComparisonCard =
        MetricComparisonCard(
            metricType = type,
            samsung = sam?.let { SourceValueSummary(it) },
            google = goo?.let { SourceValueSummary(it) },
            deltaLabel = null,
            hasSourceDisagreement = false,
            anomalies = emptyList(),
            sparkline = emptyList()
        )

    @Test
    fun morningPingIncludesOnlyMorningMetricsAndLeadsWithOvernightAbnormalities() {
        val anomalies = listOf(
            AnomalyAlert(20797, MetricType.RESTING_HR, SourceBucket.SAMSUNG, AnomalySeverity.WARNING, AnomalyReasonType.BASELINE_DRIFT, "Resting HR Drift (Samsung)", "68 bpm (+9 vs avg)", 68.0, 59.0),
            AnomalyAlert(20797, MetricType.BLOOD_PRESSURE, SourceBucket.SAMSUNG, AnomalySeverity.CRITICAL, AnomalyReasonType.CLINICAL, "High BP", "150/95", 150.0, null)
        )
        val content = PingNotificationBuilder.buildMorningContent(sampleAllTwelveCards(), anomalies)
        val body = content.lines.joinToString("\n")

        assertTrue(content.hasAbnormalities)
        assertTrue(content.lines.first().startsWith("⚠"))
        assertTrue(body.contains("Sleep"))
        assertTrue(body.contains("HRV"))
        assertTrue(body.contains("—")) // Missing Google HRV rendered cleanly
        assertTrue(body.contains("Resting HR"))
        assertTrue(body.contains("SpO₂"))

        // Must NEVER include daytime/evening metrics or daytime anomalies
        assertFalse(body.contains("Steps"))
        assertFalse(body.contains("Calories"))
        assertFalse(body.contains("Workouts"))
        assertFalse(body.contains("Day HR"))
        assertFalse(body.contains("Weight"))
        assertFalse(body.contains("High BP"))
    }

    @Test
    fun eveningPingIncludesOnlyEveningMetricsAndExcludesOvernightMetrics() {
        val anomalies = listOf(
            AnomalyAlert(20797, MetricType.SPO2, SourceBucket.GOOGLE, AnomalySeverity.WARNING, AnomalyReasonType.CLINICAL, "Low SpO₂", "93%", 93.0, null),
            AnomalyAlert(20797, MetricType.DAYTIME_HR, SourceBucket.SAMSUNG, AnomalySeverity.WARNING, AnomalyReasonType.BASELINE_DRIFT, "Day HR Drift", "88 bpm (+14)", 88.0, 74.0)
        )
        val content = PingNotificationBuilder.buildEveningContent(sampleAllTwelveCards(), anomalies)
        val body = content.lines.joinToString("\n")

        assertTrue(content.hasAbnormalities)
        assertTrue(content.lines.first().startsWith("⚠"))
        assertTrue(body.contains("Steps"))
        assertTrue(body.contains("Calories"))
        assertTrue(body.contains("Workouts"))
        assertTrue(body.contains("Day HR"))

        // Must NEVER include overnight morning metrics or overnight anomalies
        assertFalse(body.contains("Sleep"))
        assertFalse(body.contains("HRV"))
        assertFalse(body.contains("Resting HR"))
        assertFalse(body.contains("SpO₂"))
        assertFalse(body.contains("Skin Temp"))
        assertFalse(body.contains("Resp Rate"))
    }

    @Test
    fun googleOnlyMorningMetricsOmitSamsungPlaceholderInPing() {
        val cards = listOf(
            card(MetricType.HRV, null, 50.0),
            card(MetricType.RESTING_HR, null, 68.0)
        )
        val content = PingNotificationBuilder.buildMorningContent(cards, emptyList())
        val body = content.lines.joinToString("\n")

        assertTrue(body.contains("HRV: Goo 50 ms"))
        assertTrue(body.contains("Resting HR: Goo 68 bpm"))
        assertFalse(body.contains("Sam —"))
    }
}
