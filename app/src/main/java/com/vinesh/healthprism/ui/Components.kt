package com.vinesh.healthprism.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinesh.healthprism.R
import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.AnomalySeverity
import com.vinesh.healthprism.domain.model.MetricComparisonCard
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SourceBucket
import com.vinesh.healthprism.domain.model.SourceValueSummary
import com.vinesh.healthprism.domain.model.TimeRange
import com.vinesh.healthprism.ui.theme.PrismColors
import org.json.JSONObject
import java.util.Locale

@Composable
fun AbnormalitiesBanner(
    anomalies: List<AnomalyAlert>,
    modifier: Modifier = Modifier
) {
    if (anomalies.isEmpty()) return
    val hasCritical = anomalies.any { it.severity == AnomalySeverity.CRITICAL }
    val accent = if (hasCritical) PrismColors.CriticalRose else PrismColors.WarningAmber

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = accent.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = "Abnormality Alert",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${anomalies.size} ${if (anomalies.size == 1) "Abnormality" else "Abnormalities"} Flagged",
                    style = MaterialTheme.typography.titleMedium,
                    color = accent
                )
            }
            Spacer(Modifier.height(8.dp))
            anomalies.forEach { alert ->
                val dotColor = if (alert.severity == AnomalySeverity.CRITICAL) PrismColors.CriticalRose else PrismColors.WarningAmber
                Row(
                    modifier = Modifier.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${alert.title}: ${alert.detail}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun ComparisonMetricCard(
    card: MetricComparisonCard,
    range: TimeRange,
    modifier: Modifier = Modifier
) {
    val hasCritical = card.anomalies.any { it.severity == AnomalySeverity.CRITICAL }
    val hasWarning = card.anomalies.isNotEmpty()
    val borderColor = when {
        hasCritical -> PrismColors.CriticalRose.copy(alpha = 0.65f)
        hasWarning -> PrismColors.WarningAmber.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    }

    val samsungFlagged = card.anomalies.any { it.source == SourceBucket.SAMSUNG }
    val googleFlagged = card.anomalies.any { it.source == SourceBucket.GOOGLE }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = card.metricType.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (hasWarning) {
                        Spacer(Modifier.width(6.dp))
                        val badgeColor = if (hasCritical) PrismColors.CriticalRose else PrismColors.WarningAmber
                        StatusPill(text = "ALERT", color = badgeColor)
                    }
                }
                if (card.deltaLabel != null) {
                    val chipColor = if (card.hasSourceDisagreement) {
                        PrismColors.WarningAmber
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    StatusPill(
                        text = if (card.hasSourceDisagreement) "${card.deltaLabel} · Diff" else card.deltaLabel,
                        color = chipColor
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (card.showSamsungColumn) {
                    SourceColumnBox(
                        label = "Samsung",
                        iconRes = R.drawable.ic_source_samsung,
                        metricType = card.metricType,
                        summary = card.samsung,
                        range = range,
                        flagged = samsungFlagged,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (card.showGoogleColumn) {
                    SourceColumnBox(
                        label = "Google",
                        iconRes = R.drawable.ic_source_google,
                        metricType = card.metricType,
                        summary = card.google,
                        range = range,
                        flagged = googleFlagged,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (range != TimeRange.DAY && card.sparkline.any { it.samsungValue != null || it.googleValue != null }) {
                Spacer(Modifier.height(12.dp))
                DualSparklineChart(metricType = card.metricType, points = card.sparkline)
            }
        }
    }
}

@Composable
private fun SourceColumnBox(
    label: String,
    iconRes: Int,
    metricType: MetricType,
    summary: SourceValueSummary?,
    range: TimeRange,
    flagged: Boolean,
    modifier: Modifier = Modifier
) {
    val bgColor = if (flagged) {
        PrismColors.WarningAmber.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (flagged) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "⚠",
                    fontSize = 11.sp,
                    color = PrismColors.WarningAmber
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        val primaryText = summary?.let { metricType.formatValue(it.primary, it.secondary) } ?: "—"
        Text(
            text = primaryText,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (summary != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val subtitle = buildSubtitle(metricType, summary, range)
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (range == TimeRange.DAY && summary?.fiveDayBaseline != null) {
            val baseText = formatFiveDayBaseline(metricType, summary.primary, summary.fiveDayBaseline)
            Spacer(Modifier.height(2.dp))
            Text(
                text = baseText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatFiveDayBaseline(metricType: MetricType, todayValue: Double, baseline: Double): String {
    val baseFmt = metricType.formatValue(baseline)
    val diff = todayValue - baseline
    val diffLabel = when (metricType) {
        MetricType.RESTING_HR, MetricType.DAYTIME_HR -> String.format(Locale.US, " (%+.0f)", diff)
        MetricType.HRV -> String.format(Locale.US, " (%+.0f)", diff)
        MetricType.SPO2 -> String.format(Locale.US, " (%+.0f%%)", diff)
        MetricType.SKIN_TEMP -> String.format(Locale.US, " (%+.1f°)", diff)
        MetricType.RESPIRATORY_RATE -> String.format(Locale.US, " (%+.1f)", diff)
        MetricType.SLEEP -> String.format(Locale.US, " (%+.0fm)", diff)
        else -> ""
    }
    return "5d avg $baseFmt$diffLabel"
}

private fun buildSubtitle(metricType: MetricType, summary: SourceValueSummary?, range: TimeRange): String? {
    if (summary == null) return null
    if (range == TimeRange.DAY) {
        if (metricType == MetricType.SLEEP && !summary.metadataJson.isNullOrBlank()) {
            return parseSleepStages(summary.metadataJson)
        }
        if ((metricType == MetricType.DAYTIME_HR || metricType == MetricType.SPO2) &&
            summary.min != null && summary.max != null
        ) {
            return if (metricType == MetricType.SPO2) {
                "Min ${summary.min.toInt()}%"
            } else {
                "${summary.min.toInt()}–${summary.max.toInt()} bpm"
            }
        }
        return null
    } else {
        return if (metricType.isAdditive && summary.total != null) {
            val totalFmt = when (metricType) {
                MetricType.STEPS -> String.format(Locale.US, "%,d", summary.total.toInt())
                MetricType.ACTIVE_CALORIES -> "${String.format(Locale.US, "%,d", summary.total.toInt())} kcal"
                MetricType.DISTANCE -> String.format(Locale.US, "%.1f km", summary.total)
                MetricType.WORKOUTS -> "${summary.total.toInt()}m"
                MetricType.FLOORS_CLIMBED -> "${summary.total.toInt()} fl"
                else -> summary.total.toInt().toString()
            }
            "Avg/d · Total $totalFmt (${summary.daysTracked}d)"
        } else if (summary.min != null && summary.max != null) {
            "Avg · ${summary.daysTracked}d tracked"
        } else {
            "${summary.daysTracked}d tracked"
        }
    }
}

private fun parseSleepStages(json: String): String? = runCatching {
    val obj = JSONObject(json)
    val deep = obj.optLong("deep", 0)
    val rem = obj.optLong("rem", 0)
    if (deep > 0 || rem > 0) {
        "Deep ${MetricType.formatMinutesAsHoursMinutes(deep.toDouble())} · REM ${MetricType.formatMinutesAsHoursMinutes(rem.toDouble())}"
    } else null
}.getOrNull()

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

fun formatMinutesAsClock(minutesOfDay: Int): String {
    val h = (minutesOfDay / 60).coerceIn(0, 23)
    val m = (minutesOfDay % 60).coerceIn(0, 59)
    return String.format(Locale.US, "%02d:%02d", h, m)
}
