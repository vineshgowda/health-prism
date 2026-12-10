package com.vinesh.healthprism.domain.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MetricContext {
    MORNING,
    EVENING
}

enum class SourceBucket(val shortLabel: String, val fullLabel: String) {
    SAMSUNG("Sam", "Samsung"),
    GOOGLE("Goo", "Google"),
    OTHER("Other", "Other")
}

enum class TimeRange(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month")
}

enum class AnomalySeverity {
    WARNING,
    CRITICAL
}

enum class AnomalyReasonType {
    CLINICAL,
    BASELINE_DRIFT
}

enum class SensitivityLevel(val label: String, val sigmaMultiplier: Double) {
    RELAXED("Relaxed (2.5σ)", 2.5),
    STANDARD("Standard (2.0σ)", 2.0),
    SENSITIVE("Sensitive (1.5σ)", 1.5)
}

enum class MetricType(
    val displayName: String,
    val shortName: String,
    val unit: String,
    val context: MetricContext,
    val isAdditive: Boolean,
    val defaultOnWidget: Boolean,
    val supportedBySamsungHealthConnect: Boolean
) {
    // Overnight / Morning Recovery (6 metrics)
    SLEEP("Sleep", "Sleep", "min", MetricContext.MORNING, isAdditive = false, defaultOnWidget = true, supportedBySamsungHealthConnect = true),
    HRV("Overnight HRV", "HRV", "ms", MetricContext.MORNING, isAdditive = false, defaultOnWidget = true, supportedBySamsungHealthConnect = false),
    RESTING_HR("Resting HR", "Resting HR", "bpm", MetricContext.MORNING, isAdditive = false, defaultOnWidget = true, supportedBySamsungHealthConnect = false),
    SPO2("Overnight SpO₂", "SpO₂", "%", MetricContext.MORNING, isAdditive = false, defaultOnWidget = true, supportedBySamsungHealthConnect = true),
    SKIN_TEMP("Skin Temp", "Skin Temp", "°C", MetricContext.MORNING, isAdditive = false, defaultOnWidget = true, supportedBySamsungHealthConnect = false),
    RESPIRATORY_RATE("Respiratory Rate", "Resp Rate", "br/m", MetricContext.MORNING, isAdditive = false, defaultOnWidget = false, supportedBySamsungHealthConnect = false),

    // Daytime / Evening Activity & Vitals (6 metrics)
    STEPS("Steps", "Steps", "steps", MetricContext.EVENING, isAdditive = true, defaultOnWidget = true, supportedBySamsungHealthConnect = true),
    ACTIVE_CALORIES("Calories Burned", "Calories", "kcal", MetricContext.EVENING, isAdditive = true, defaultOnWidget = true, supportedBySamsungHealthConnect = true),
    WORKOUTS("Workouts", "Workouts", "min", MetricContext.EVENING, isAdditive = true, defaultOnWidget = true, supportedBySamsungHealthConnect = true),
    DAYTIME_HR("Daytime HR", "Day HR", "bpm", MetricContext.EVENING, isAdditive = false, defaultOnWidget = false, supportedBySamsungHealthConnect = true),
    WEIGHT_BODY_FAT("Weight / Body Fat", "Weight", "kg", MetricContext.EVENING, isAdditive = false, defaultOnWidget = false, supportedBySamsungHealthConnect = true),
    BLOOD_PRESSURE("Blood Pressure", "BP", "mmHg", MetricContext.EVENING, isAdditive = false, defaultOnWidget = false, supportedBySamsungHealthConnect = true);

    fun formatValue(primary: Double, secondary: Double? = null): String = when (this) {
        SLEEP -> formatMinutesAsHoursMinutes(primary)
        HRV -> "${primary.roundToInt()} ms"
        RESTING_HR -> "${primary.roundToInt()} bpm"
        SPO2 -> "${primary.roundToInt()}%"
        SKIN_TEMP -> String.format(Locale.US, "%+.1f°C", primary)
        RESPIRATORY_RATE -> String.format(Locale.US, "%.1f br/m", primary)
        STEPS -> String.format(Locale.US, "%,d", primary.roundToInt())
        ACTIVE_CALORIES -> "${String.format(Locale.US, "%,d", primary.roundToInt())} kcal"
        WORKOUTS -> {
            val mins = primary.roundToInt()
            val sessions = secondary?.roundToInt() ?: 0
            if (sessions > 0) "${mins}m ($sessions)" else "${mins}m"
        }
        DAYTIME_HR -> "${primary.roundToInt()} bpm"
        WEIGHT_BODY_FAT -> {
            val w = String.format(Locale.US, "%.1f kg", primary)
            if (secondary != null) "$w · ${String.format(Locale.US, "%.1f%%", secondary)}" else w
        }
        BLOOD_PRESSURE -> {
            val sys = primary.roundToInt()
            val dia = secondary?.roundToInt() ?: 0
            if (dia > 0) "$sys/$dia mmHg" else "$sys mmHg"
        }
    }

    fun formatDelta(diff: Double): String {
        val absDiff = abs(diff)
        return when (this) {
            SLEEP -> "Δ ${absDiff.roundToInt()}m"
            HRV -> "Δ ${absDiff.roundToInt()} ms"
            RESTING_HR, DAYTIME_HR -> "Δ ${absDiff.roundToInt()} bpm"
            SPO2 -> "Δ ${String.format(Locale.US, "%.1f%%", absDiff)}"
            SKIN_TEMP -> "Δ ${String.format(Locale.US, "%.1f°C", absDiff)}"
            RESPIRATORY_RATE -> "Δ ${String.format(Locale.US, "%.1f", absDiff)}"
            STEPS -> "Δ ${String.format(Locale.US, "%,d", absDiff.roundToInt())}"
            ACTIVE_CALORIES -> "Δ ${absDiff.roundToInt()} kcal"
            WORKOUTS -> "Δ ${absDiff.roundToInt()}m"
            WEIGHT_BODY_FAT -> "Δ ${String.format(Locale.US, "%.1f kg", absDiff)}"
            BLOOD_PRESSURE -> "Δ ${absDiff.roundToInt()} mmHg"
        }
    }

    companion object {
        fun morningMetrics(): List<MetricType> = entries.filter { it.context == MetricContext.MORNING }
        fun eveningMetrics(): List<MetricType> = entries.filter { it.context == MetricContext.EVENING }
        fun defaultWidgetMetrics(): Set<MetricType> = entries.filter { it.defaultOnWidget }.toSet()

        fun formatMinutesAsHoursMinutes(totalMinutes: Double): String {
            val mins = totalMinutes.roundToInt().coerceAtLeast(0)
            val h = mins / 60
            val m = mins % 60
            return if (h > 0) "${h}h ${String.format(Locale.US, "%02d", m)}m" else "${m}m"
        }
    }
}

data class DailyMetric(
    val epochDay: Long,
    val metricType: MetricType,
    val source: SourceBucket,
    val primaryValue: Double,
    val secondaryValue: Double? = null,
    val minValue: Double? = null,
    val maxValue: Double? = null,
    val sampleCount: Int = 1,
    val metadataJson: String? = null,
    val sourceUpdatedAtMs: Long = 0L
)

data class SourceValueSummary(
    val primary: Double,
    val secondary: Double? = null,
    val total: Double? = null,
    val min: Double? = null,
    val max: Double? = null,
    val daysTracked: Int = 1,
    val metadataJson: String? = null
)

data class SparklinePoint(
    val epochDay: Long,
    val samsungValue: Double?,
    val googleValue: Double?
)

data class AnomalyAlert(
    val epochDay: Long,
    val metricType: MetricType,
    val source: SourceBucket,
    val severity: AnomalySeverity,
    val reasonType: AnomalyReasonType,
    val title: String,
    val detail: String,
    val observedValue: Double,
    val baselineMean: Double?
)

data class MetricComparisonCard(
    val metricType: MetricType,
    val samsung: SourceValueSummary?,
    val google: SourceValueSummary?,
    val deltaLabel: String?,
    val hasSourceDisagreement: Boolean,
    val anomalies: List<AnomalyAlert>,
    val sparkline: List<SparklinePoint>
) {
    val showSamsungColumn: Boolean
        get() = metricType.supportedBySamsungHealthConnect || samsung != null
}
