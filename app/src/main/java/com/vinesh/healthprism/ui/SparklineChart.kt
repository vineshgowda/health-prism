package com.vinesh.healthprism.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.vinesh.healthprism.domain.model.SparklinePoint
import com.vinesh.healthprism.ui.theme.PrismColors

@Composable
fun DualSparklineChart(
    points: List<SparklinePoint>,
    modifier: Modifier = Modifier,
    samsungColor: Color = PrismColors.SamsungSapphire,
    googleColor: Color = PrismColors.GoogleEmerald,
    gridColor: Color = Color(0x2294A3B8)
) {
    val allValues = points.flatMap { listOfNotNull(it.samsungValue, it.googleValue) }
    if (points.size < 2 || allValues.isEmpty()) return

    val minVal = allValues.minOrNull() ?: 0.0
    val maxVal = allValues.maxOrNull() ?: 1.0
    val span = (maxVal - minVal).takeIf { it > 1e-6 } ?: 1.0

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
    ) {
        val padY = 6.dp.toPx()
        val padX = 4.dp.toPx()
        val usableW = (size.width - padX * 2).coerceAtLeast(1f)
        val usableH = (size.height - padY * 2).coerceAtLeast(1f)

        // Subtle baseline reference lines
        drawLine(gridColor, Offset(padX, padY), Offset(size.width - padX, padY), strokeWidth = 1f)
        drawLine(gridColor, Offset(padX, size.height / 2f), Offset(size.width - padX, size.height / 2f), strokeWidth = 1f)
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
                    val norm = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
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
