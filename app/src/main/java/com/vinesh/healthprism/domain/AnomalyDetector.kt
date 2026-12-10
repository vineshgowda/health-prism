package com.vinesh.healthprism.domain

import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.AnomalyReasonType
import com.vinesh.healthprism.domain.model.AnomalySeverity
import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SensitivityLevel
import com.vinesh.healthprism.domain.model.SourceBucket
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

object AnomalyDetector {

    private const val MIN_BASELINE_DAYS = 7

    private val EXCLUDED_ACTIVITY_METRICS = setOf(
        MetricType.STEPS,
        MetricType.ACTIVE_CALORIES,
        MetricType.DISTANCE,
        MetricType.WORKOUTS,
        MetricType.FLOORS_CLIMBED,
        MetricType.HYDRATION,
        MetricType.NUTRITION
    )

    fun detectForDay(
        epochDay: Long,
        todayMetrics: List<DailyMetric>,
        historyProvider: (MetricType, SourceBucket) -> List<Double>,
        sensitivity: SensitivityLevel,
        secondaryHistoryProvider: (MetricType, SourceBucket) -> List<Double> = { _, _ -> emptyList() }
    ): List<AnomalyAlert> {
        val alerts = mutableListOf<AnomalyAlert>()

        for (metric in todayMetrics) {
            if (metric.source == SourceBucket.OTHER) continue
            if (metric.metricType in EXCLUDED_ACTIVITY_METRICS) continue
            if (metric.primaryValue.isNaN() || metric.primaryValue.isInfinite()) continue

            val clinical = checkClinicalBounds(epochDay, metric)
            if (clinical != null) {
                alerts.add(clinical)
                continue
            }

            val history = historyProvider(metric.metricType, metric.source)
                .filter { !it.isNaN() && !it.isInfinite() }
            val secondaryHistory = secondaryHistoryProvider(metric.metricType, metric.source)
                .filter { !it.isNaN() && !it.isInfinite() }
            if (history.size >= MIN_BASELINE_DAYS) {
                checkBaselineDrift(epochDay, metric, history, secondaryHistory, sensitivity)?.let { alerts.add(it) }
            }
        }

        return alerts.sortedByDescending { it.severity == AnomalySeverity.CRITICAL }
    }

    private fun checkClinicalBounds(epochDay: Long, metric: DailyMetric): AnomalyAlert? {
        val v = metric.primaryValue
        val sec = metric.secondaryValue
        val src = metric.source.fullLabel

        return when (metric.metricType) {
            MetricType.SPO2 -> when {
                v < 90.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "Low SpO₂ ($src)", "${metric.metricType.formatValue(v)} (< 90%)")
                v < 94.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Low SpO₂ ($src)", "${metric.metricType.formatValue(v)} (< 94%)")
                else -> null
            }
            MetricType.RESTING_HR -> when {
                v > 100.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "High Resting HR ($src)", "${metric.metricType.formatValue(v)} (> 100 bpm)")
                v < 40.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "Very Low Resting HR ($src)", "${metric.metricType.formatValue(v)} (< 40 bpm)")
                v > 90.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Elevated Resting HR ($src)", "${metric.metricType.formatValue(v)} (> 90 bpm)")
                v < 45.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Low Resting HR ($src)", "${metric.metricType.formatValue(v)} (< 45 bpm)")
                else -> null
            }
            MetricType.RESPIRATORY_RATE -> when {
                v > 21.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "High Resp Rate ($src)", "${metric.metricType.formatValue(v)} (> 21 br/m)")
                v < 10.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Low Resp Rate ($src)", "${metric.metricType.formatValue(v)} (< 10 br/m)")
                else -> null
            }
            MetricType.SKIN_TEMP -> when {
                v >= 1.2 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "Elevated Skin Temp ($src)", "${metric.metricType.formatValue(v)} (≥ +1.2°C)")
                v >= 0.8 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Warm Skin Temp ($src)", "${metric.metricType.formatValue(v)} (≥ +0.8°C)")
                else -> null
            }
            MetricType.BLOOD_PRESSURE -> {
                val dia = sec ?: 0.0
                when {
                    v >= 145.0 || dia >= 95.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "High Blood Pressure ($src)", "${metric.metricType.formatValue(v, sec)} (≥ 145/95)")
                    v >= 135.0 || dia >= 85.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Elevated Blood Pressure ($src)", "${metric.metricType.formatValue(v, sec)} (≥ 135/85)")
                    else -> null
                }
            }
            MetricType.SLEEP -> when {
                v < 300.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Short Sleep ($src)", "${metric.metricType.formatValue(v)} (< 5h)")
                else -> null
            }
            MetricType.BLOOD_GLUCOSE -> when {
                v < 70.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "Low Blood Glucose ($src)", "${metric.metricType.formatValue(v)} (< 70 mg/dL)")
                v > 200.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "High Blood Glucose ($src)", "${metric.metricType.formatValue(v)} (> 200 mg/dL)")
                v > 180.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Elevated Blood Glucose ($src)", "${metric.metricType.formatValue(v)} (> 180 mg/dL)")
                else -> null
            }
            MetricType.BODY_TEMPERATURE -> when {
                v >= 39.0 -> clinicalAlert(epochDay, metric, AnomalySeverity.CRITICAL, "High Fever ($src)", "${metric.metricType.formatValue(v)} (≥ 39.0°C)")
                v >= 37.8 -> clinicalAlert(epochDay, metric, AnomalySeverity.WARNING, "Elevated Body Temp ($src)", "${metric.metricType.formatValue(v)} (≥ 37.8°C)")
                else -> null
            }
            else -> null
        }
    }

    private fun checkBaselineDrift(
        epochDay: Long,
        metric: DailyMetric,
        history: List<Double>,
        secondaryHistory: List<Double>,
        sensitivity: SensitivityLevel
    ): AnomalyAlert? {
        val mean = history.average()
        val variance = history.map { (it - mean) * (it - mean) }.average()
        val stdDev = sqrt(variance)
        val k = sensitivity.sigmaMultiplier
        val v = metric.primaryValue
        val delta = v - mean
        val absDelta = abs(delta)

        // When sigma == 0 (zero-variance baseline), statistical sigma check passes automatically
        // ONLY IF the practical floor below is also breached.
        fun exceedsSigma(signedDiff: Double): Boolean =
            if (stdDev <= 1e-9) signedDiff > 0.0 else signedDiff > k * stdDev

        val src = metric.source.fullLabel
        val type = metric.metricType

        val detail: String? = when (type) {
            MetricType.HRV -> {
                val drop = mean - v
                val pctDrop = if (mean > 0.0) drop / mean else 0.0
                if (drop > 0.0 && pctDrop >= 0.20 && exceedsSigma(drop)) {
                    "${type.formatValue(v)} (-${(pctDrop * 100).toInt()}% vs ${type.formatValue(mean)} avg)"
                } else null
            }
            MetricType.SPO2 -> {
                val drop = mean - v
                if (drop >= 2.0 && exceedsSigma(drop)) {
                    "${type.formatValue(v)} (-${String.format(Locale.US, "%.1f%%", drop)} vs avg)"
                } else null
            }
            MetricType.SLEEP -> {
                val deficit = mean - v
                if (deficit >= 90.0 && exceedsSigma(deficit)) {
                    "${type.formatValue(v)} (-${deficit.toInt()}m vs ${type.formatValue(mean)} avg)"
                } else null
            }
            MetricType.RESTING_HR -> {
                if (absDelta >= 5.0 && exceedsSigma(absDelta)) {
                    "${type.formatValue(v)} (${String.format(Locale.US, "%+.0f", delta)} vs avg)"
                } else null
            }
            MetricType.SKIN_TEMP -> {
                if (absDelta >= 0.5 && exceedsSigma(absDelta)) {
                    "${type.formatValue(v)} (${String.format(Locale.US, "%+.1f°C", delta)} vs avg)"
                } else null
            }
            MetricType.RESPIRATORY_RATE -> {
                if (absDelta >= 2.5 && exceedsSigma(absDelta)) {
                    "${type.formatValue(v)} (${String.format(Locale.US, "%+.1f", delta)} vs avg)"
                } else null
            }
            MetricType.DAYTIME_HR -> {
                if (metric.sampleCount >= 3 && absDelta >= 10.0 && exceedsSigma(absDelta)) {
                    "${type.formatValue(v)} (${String.format(Locale.US, "%+.0f", delta)} vs avg)"
                } else null
            }
            MetricType.BLOOD_PRESSURE -> {
                val sysFlag = delta >= 12.0 && exceedsSigma(delta)
                val diaVal = metric.secondaryValue
                val diaFlag = if (diaVal != null && secondaryHistory.size >= MIN_BASELINE_DAYS) {
                    val diaMean = secondaryHistory.average()
                    val diaStd = sqrt(secondaryHistory.map { (it - diaMean) * (it - diaMean) }.average())
                    val diaDelta = diaVal - diaMean
                    val diaExceeds = if (diaStd <= 1e-9) diaDelta > 0.0 else diaDelta > k * diaStd
                    if (diaDelta >= 8.0 && diaExceeds) diaDelta else null
                } else null

                when {
                    sysFlag -> "${type.formatValue(v, diaVal)} (${String.format(Locale.US, "%+.0f", delta)} sys vs avg)"
                    diaFlag != null -> "${type.formatValue(v, diaVal)} (${String.format(Locale.US, "%+.0f", diaFlag)} dia vs avg)"
                    else -> null
                }
            }
            MetricType.WEIGHT_BODY_FAT -> {
                if (absDelta >= 2.0) {
                    "${type.formatValue(v, metric.secondaryValue)} (${String.format(Locale.US, "%+.1f kg", delta)} vs avg)"
                } else null
            }
            else -> null
        }

        return detail?.let {
            AnomalyAlert(
                epochDay = epochDay,
                metricType = type,
                source = metric.source,
                severity = AnomalySeverity.WARNING,
                reasonType = AnomalyReasonType.BASELINE_DRIFT,
                title = "${type.shortName} Drift ($src)",
                detail = it,
                observedValue = v,
                baselineMean = mean
            )
        }
    }

    private fun clinicalAlert(
        epochDay: Long,
        metric: DailyMetric,
        severity: AnomalySeverity,
        title: String,
        detail: String
    ): AnomalyAlert = AnomalyAlert(
        epochDay = epochDay,
        metricType = metric.metricType,
        source = metric.source,
        severity = severity,
        reasonType = AnomalyReasonType.CLINICAL,
        title = title,
        detail = detail,
        observedValue = metric.primaryValue,
        baselineMean = null
    )
}
