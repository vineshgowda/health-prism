package com.vinesh.healthprism.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SparklinePoint
import com.vinesh.healthprism.ui.theme.PrismColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class SparklineAxisTicks(
    val minVal: Double,
    val maxVal: Double,
    val maxLabel: String,
    val midLabel: String,
    val minLabel: String
)

object SparklineAxisFormatter {

    fun compute(metricType: MetricType, values: List<Double>): SparklineAxisTicks {
        val rawMin = values.minOrNull() ?: 0.0
        val rawMax = values.maxOrNull() ?: 1.0
        val (minVal, maxVal) = if (abs(rawMax - rawMin) < 1e-6) {
            val pad = defaultPadFor(metricType, rawMin)
            (rawMin - pad) to (rawMax + pad)
        } else {
            rawMin to rawMax
        }
        val midVal = (minVal + maxVal) / 2.0
        return SparklineAxisTicks(
            minVal = minVal,
            maxVal = maxVal,
            maxLabel = formatTick(metricType, maxVal),
            midLabel = formatTick(metricType, midVal),
            minLabel = formatTick(metricType, minVal)
        )
    }

    private fun defaultPadFor(type: MetricType, center: Double): Double = when (type) {
        MetricType.SPO2 -> 1.0
        MetricType.SKIN_TEMP, MetricType.BODY_TEMPERATURE -> 0.5
        MetricType.DISTANCE, MetricType.HYDRATION -> 0.5
        MetricType.SLEEP -> 30.0
        MetricType.STEPS -> (center * 0.1).coerceAtLeast(500.0)
        MetricType.ACTIVE_CALORIES, MetricType.NUTRITION, MetricType.BASAL_METABOLIC_RATE -> 100.0
        else -> (abs(center) * 0.1).coerceAtLeast(1.0)
    }

    fun formatTick(type: MetricType, value: Double): String = when (type) {
        MetricType.SLEEP -> MetricType.formatMinutesAsHoursMinutes(value)
        MetricType.STEPS, MetricType.ACTIVE_CALORIES, MetricType.NUTRITION, MetricType.BASAL_METABOLIC_RATE -> {
            if (abs(value) >= 1000.0) {
                String.format(Locale.US, "%.1fk", value / 1000.0)
            } else {
                value.roundToInt().toString()
            }
        }
        MetricType.SPO2 -> "${value.roundToInt()}%"
        MetricType.SKIN_TEMP -> String.format(Locale.US, "%+.1f°", value)
        MetricType.BODY_TEMPERATURE -> String.format(Locale.US, "%.1f°", value)
        MetricType.DISTANCE -> String.format(Locale.US, "%.1fkm", value)
        MetricType.HYDRATION -> String.format(Locale.US, "%.1fL", value)
        MetricType.RESPIRATORY_RATE, MetricType.VO2_MAX, MetricType.WEIGHT_BODY_FAT ->
            String.format(Locale.US, "%.1f", value)
        MetricType.HRV, MetricType.RESTING_HR, MetricType.DAYTIME_HR,
        MetricType.WORKOUTS, MetricType.FLOORS_CLIMBED,
        MetricType.BLOOD_PRESSURE, MetricType.BLOOD_GLUCOSE -> value.roundToInt().toString()
    }
}

@Composable
fun DualSparklineChart(
    metricType: MetricType,
    points: List<SparklinePoint>,
    modifier: Modifier = Modifier,
    samsungColor: Color = PrismColors.SamsungSapphire,
    googleColor: Color = PrismColors.GoogleEmerald,
    gridColor: Color = Color(0x3094A3B8)
) {
    val allValues = remember(points) {
        points.flatMap { listOfNotNull(it.samsungValue, it.googleValue) }
    }
    if (points.size < 2 || allValues.isEmpty()) return

    val ticks = remember(metricType, allValues) {
        SparklineAxisFormatter.compute(metricType, allValues)
    }
    val span = (ticks.maxVal - ticks.minVal).takeIf { it > 1e-6 } ?: 1.0
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    val dateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
    val startDateLabel = remember(points.first().epochDay) {
        LocalDate.ofEpochDay(points.first().epochDay).format(dateFmt)
    }
    val midDateLabel = remember(points[points.size / 2].epochDay) {
        LocalDate.ofEpochDay(points[points.size / 2].epochDay).format(dateFmt)
    }
    val endDateLabel = remember(points.last().epochDay) {
        LocalDate.ofEpochDay(points.last().epochDay).format(dateFmt)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Y-axis reference labels (Max / Mid / Min)
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .fillMaxHeight()
                    .padding(end = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = ticks.maxLabel,
                    fontSize = 10.sp,
                    color = labelColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
                Text(
                    text = ticks.midLabel,
                    fontSize = 10.sp,
                    color = labelColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
                Text(
                    text = ticks.minLabel,
                    fontSize = 10.sp,
                    color = labelColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }

            // Chart Canvas
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                val padY = 6.dp.toPx()
                val padX = 4.dp.toPx()
                val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                val usableH = (size.height - padY * 2).coerceAtLeast(1f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)

                // Horizontal reference gridlines aligned to Max / Mid / Min
                drawLine(gridColor, Offset(padX, padY), Offset(size.width - padX, padY), strokeWidth = 1f, pathEffect = dash)
                drawLine(gridColor, Offset(padX, size.height / 2f), Offset(size.width - padX, size.height / 2f), strokeWidth = 1f, pathEffect = dash)
                drawLine(gridColor, Offset(padX, size.height - padY), Offset(size.width - padX, size.height - padY), strokeWidth = 1f)

                fun drawSeries(extractor: (SparklinePoint) -> Double?, color: Color) {
                    val path = Path()
                    var inSegment = false
                    val dotPoints = mutableListOf<Offset>()
                    val denom = (points.size - 1).coerceAtLeast(1)

                    points.forEachIndexed { idx, pt ->
                        val v = extractor(pt)
                        if (v == null) {
                            inSegment = false
                        } else {
                            val x = padX + usableW * (idx.toFloat() / denom.toFloat())
                            val norm = ((v - ticks.minVal) / span).toFloat().coerceIn(0f, 1f)
                            val y = size.height - padY - (norm * usableH)
                            if (!inSegment) {
                                path.moveTo(x, y)
                                inSegment = true
                            } else {
                                path.lineTo(x, y)
                            }
                            dotPoints.add(Offset(x, y))
                        }
                    }

                    if (dotPoints.size >= 2) {
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    if (dotPoints.size <= 10) {
                        dotPoints.forEach { offset ->
                            drawCircle(color = color, radius = 3.dp.toPx(), center = offset)
                        }
                    } else if (dotPoints.isNotEmpty()) {
                        drawCircle(color = color, radius = 3.2.dp.toPx(), center = dotPoints.last())
                    }
                }

                drawSeries({ it.samsungValue }, samsungColor)
                drawSeries({ it.googleValue }, googleColor)
            }
        }

        // X-axis date reference row aligned under chart area
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 46.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = startDateLabel, fontSize = 10.sp, color = labelColor)
            Text(text = midDateLabel, fontSize = 10.sp, color = labelColor)
            Text(text = endDateLabel, fontSize = 10.sp, color = labelColor)
        }
    }
}
