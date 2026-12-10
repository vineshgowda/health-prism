package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.MetricContext
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SensitivityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthModelsTest {

    @Test
    fun metricCatalogHasAllTwentyHealthConnectMetrics() {
        assertEquals(20, MetricType.entries.size)
    }

    @Test
    fun morningMetricsContainOnlyOvernightRecoveryMetrics() {
        val expected = setOf(
            MetricType.SLEEP,
            MetricType.HRV,
            MetricType.RESTING_HR,
            MetricType.SPO2,
            MetricType.SKIN_TEMP,
            MetricType.RESPIRATORY_RATE,
            MetricType.BODY_TEMPERATURE
        )
        assertEquals(expected, MetricType.morningMetrics().toSet())
        assertTrue(MetricType.morningMetrics().all { it.context == MetricContext.MORNING })
    }

    @Test
    fun eveningMetricsContainOnlyDaytimeMetrics() {
        val expected = setOf(
            MetricType.STEPS,
            MetricType.ACTIVE_CALORIES,
            MetricType.DISTANCE,
            MetricType.WORKOUTS,
            MetricType.DAYTIME_HR,
            MetricType.VO2_MAX,
            MetricType.BASAL_METABOLIC_RATE,
            MetricType.FLOORS_CLIMBED,
            MetricType.HYDRATION,
            MetricType.NUTRITION,
            MetricType.WEIGHT_BODY_FAT,
            MetricType.BLOOD_PRESSURE,
            MetricType.BLOOD_GLUCOSE
        )
        assertEquals(expected, MetricType.eveningMetrics().toSet())
        assertTrue(MetricType.eveningMetrics().all { it.context == MetricContext.EVENING })
    }

    @Test
    fun morningAndEveningMetricsAreDisjointAndComplete() {
        val morning = MetricType.morningMetrics().toSet()
        val evening = MetricType.eveningMetrics().toSet()
        assertTrue(morning.intersect(evening).isEmpty())
        assertEquals(MetricType.entries.toSet(), morning + evening)
    }

    @Test
    fun defaultWidgetMetricsHasEightCoreMetrics() {
        assertEquals(8, MetricType.defaultWidgetMetrics().size)
    }

    @Test
    fun sensitivitySigmaMultipliersMatchSpec() {
        assertEquals(2.5, SensitivityLevel.RELAXED.sigmaMultiplier, 0.0001)
        assertEquals(2.0, SensitivityLevel.STANDARD.sigmaMultiplier, 0.0001)
        assertEquals(1.5, SensitivityLevel.SENSITIVE.sigmaMultiplier, 0.0001)
    }

    @Test
    fun widgetEmptyStateIsTrueWhenAllCardsHaveNoSourceValues() {
        val emptyCards = MetricType.defaultWidgetMetrics().map {
            com.vinesh.healthprism.domain.model.MetricComparisonCard(
                metricType = it,
                samsung = null,
                google = null,
                deltaLabel = null,
                hasSourceDisagreement = false,
                anomalies = emptyList(),
                sparkline = emptyList()
            )
        }
        assertTrue(com.vinesh.healthprism.widget.HealthPrismWidgetState.shouldShowEmptyState(emptyCards))
    }

    @Test
    fun samsungUnsupportedMetricsHideSamsungColumnUnlessDataExists() {
        val googleOnly = setOf(
            MetricType.HRV,
            MetricType.RESTING_HR,
            MetricType.SKIN_TEMP,
            MetricType.RESPIRATORY_RATE
        )
        googleOnly.forEach { metric ->
            assertEquals(false, metric.supportedBySamsungHealthConnect)
            val cardNoSam = com.vinesh.healthprism.domain.model.MetricComparisonCard(
                metricType = metric,
                samsung = null,
                google = com.vinesh.healthprism.domain.model.SourceValueSummary(50.0),
                deltaLabel = null,
                hasSourceDisagreement = false,
                anomalies = emptyList(),
                sparkline = emptyList()
            )
            assertEquals(false, cardNoSam.showSamsungColumn)

            val cardWithSam = cardNoSam.copy(samsung = com.vinesh.healthprism.domain.model.SourceValueSummary(48.0))
            assertEquals(true, cardWithSam.showSamsungColumn)
        }

        val dualCard = com.vinesh.healthprism.domain.model.MetricComparisonCard(
            metricType = MetricType.STEPS,
            samsung = null,
            google = com.vinesh.healthprism.domain.model.SourceValueSummary(6000.0),
            deltaLabel = null,
            hasSourceDisagreement = false,
            anomalies = emptyList(),
            sparkline = emptyList()
        )
        assertEquals(true, dualCard.showSamsungColumn)
        assertEquals(true, dualCard.showGoogleColumn)

        val samsungOnlyBmr = com.vinesh.healthprism.domain.model.MetricComparisonCard(
            metricType = MetricType.BASAL_METABOLIC_RATE,
            samsung = com.vinesh.healthprism.domain.model.SourceValueSummary(1720.0),
            google = null,
            deltaLabel = null,
            hasSourceDisagreement = false,
            anomalies = emptyList(),
            sparkline = emptyList()
        )
        assertEquals(true, samsungOnlyBmr.showSamsungColumn)
        assertEquals(false, samsungOnlyBmr.showGoogleColumn)
    }
}
