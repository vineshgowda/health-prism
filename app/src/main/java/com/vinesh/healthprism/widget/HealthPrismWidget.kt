package com.vinesh.healthprism.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.vinesh.healthprism.HealthPrismApp
import com.vinesh.healthprism.MainActivity
import com.vinesh.healthprism.R
import com.vinesh.healthprism.domain.AggregationEngine
import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.AnomalySeverity
import com.vinesh.healthprism.domain.model.MetricComparisonCard
import com.vinesh.healthprism.domain.model.TimeRange
import com.vinesh.healthprism.worker.ScheduleManager
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WidgetBg = ColorProvider(Color(0xFF0B1226))
private val WidgetCardBg = ColorProvider(Color(0xFF141E36))
private val WidgetAlertBg = ColorProvider(Color(0xFF3B1A24))
private val WidgetWarnBg = ColorProvider(Color(0xFF332612))
private val WidgetTextPrimary = ColorProvider(Color(0xFFF1F5F9))
private val WidgetTextMuted = ColorProvider(Color(0xFF94A3B8))
private val WidgetSamsung = ColorProvider(Color(0xFF38BDF8))
private val WidgetGoogle = ColorProvider(Color(0xFF34D399))
private val WidgetAmber = ColorProvider(Color(0xFFF59E0B))
private val WidgetRose = ColorProvider(Color(0xFFF43F5E))

object HealthPrismWidgetState {
    fun shouldShowEmptyState(cards: List<MetricComparisonCard>): Boolean =
        cards.isEmpty() || cards.none { it.samsung != null || it.google != null }
}

class HealthPrismWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as HealthPrismApp
        val today = LocalDate.now()
        val todayEpoch = today.toEpochDay()
        val prefs = app.preferences.current()
        val dao = app.database.dao()

        val metrics = dao.getMetricsInRange(todayEpoch, todayEpoch).mapNotNull { it.toDomain() }
        val anomalies = dao.getAnomaliesForDay(todayEpoch).mapNotNull { it.toDomain() }
        val latestSync = dao.getLatestSyncLog()
        val cards = AggregationEngine.buildComparisons(
            metrics = metrics,
            enabledMetrics = prefs.widgetMetrics,
            rangeStart = today,
            rangeEnd = today,
            range = TimeRange.DAY,
            anomalies = anomalies
        )

        val syncLabel = latestSync?.let { log ->
            val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
            Instant.ofEpochMilli(log.timestampMs).atZone(ZoneId.systemDefault()).format(fmt)
        } ?: "—"

        provideContent {
            HealthPrismWidgetContent(
                cards = cards,
                anomalies = anomalies,
                syncLabel = syncLabel
            )
        }
    }
}

@Composable
private fun HealthPrismWidgetContent(
    cards: List<MetricComparisonCard>,
    anomalies: List<AnomalyAlert>,
    syncLabel: String
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(WidgetBg)
            .padding(14.dp)
    ) {
        // Header Row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                Text(
                    text = "HealthPrism · Today",
                    style = TextStyle(
                        color = WidgetTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    text = "Synced $syncLabel",
                    style = TextStyle(color = WidgetTextMuted, fontSize = 11.sp)
                )
            }

            Box(
                modifier = GlanceModifier
                    .cornerRadius(12.dp)
                    .background(WidgetCardBg)
                    .clickable(actionRunCallback<RefreshWidgetAction>())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "↻ Sync",
                    style = TextStyle(
                        color = WidgetSamsung,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }

        // Compact Abnormalities Strip
        if (anomalies.isNotEmpty()) {
            Spacer(GlanceModifier.height(8.dp))
            val hasCritical = anomalies.any { it.severity == AnomalySeverity.CRITICAL }
            val stripBg = if (hasCritical) WidgetAlertBg else WidgetWarnBg
            val stripAccent = if (hasCritical) WidgetRose else WidgetAmber
            val topText = anomalies.take(2).joinToString(" · ") { "${it.metricType.shortName}: ${it.detail}" }

            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .cornerRadius(12.dp)
                    .background(stripBg)
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "⚠ ${anomalies.size} ${if (anomalies.size == 1) "Abnormality" else "Abnormalities"}",
                    style = TextStyle(color = stripAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
                Text(
                    text = topText,
                    style = TextStyle(color = WidgetTextPrimary, fontSize = 11.sp),
                    maxLines = 2
                )
            }
        }

        Spacer(GlanceModifier.height(8.dp))

        // Column Header Row
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Metric",
                style = TextStyle(color = WidgetTextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight()
            )
            Row(
                modifier = GlanceModifier.width(84.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_source_samsung),
                    contentDescription = "Samsung",
                    modifier = GlanceModifier.size(14.dp)
                )
                Spacer(GlanceModifier.width(4.dp))
                Text(
                    text = "Samsung",
                    style = TextStyle(color = WidgetSamsung, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
            }
            Row(
                modifier = GlanceModifier.width(84.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_source_google),
                    contentDescription = "Google",
                    modifier = GlanceModifier.size(14.dp)
                )
                Spacer(GlanceModifier.width(4.dp))
                Text(
                    text = "Google",
                    style = TextStyle(color = WidgetGoogle, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
            }
        }

        if (HealthPrismWidgetState.shouldShowEmptyState(cards)) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tap to connect Health Connect & choose metrics",
                    style = TextStyle(color = WidgetTextMuted, fontSize = 12.sp)
                )
            }
        } else {
            LazyColumn(
                modifier = GlanceModifier.fillMaxSize()
            ) {
                items(cards, itemId = { it.metricType.ordinal.toLong() }) { card ->
                    val flagged = card.anomalies.isNotEmpty()
                    val critical = card.anomalies.any { it.severity == AnomalySeverity.CRITICAL }
                    val rowBg = when {
                        critical -> WidgetAlertBg
                        flagged -> WidgetWarnBg
                        else -> WidgetCardBg
                    }
                    val samVal = if (card.showSamsungColumn) {
                        card.samsung?.let { card.metricType.formatValue(it.primary, it.secondary) } ?: "—"
                    } else {
                        ""
                    }
                    val gooVal = if (card.showGoogleColumn) {
                        card.google?.let { card.metricType.formatValue(it.primary, it.secondary) } ?: "—"
                    } else {
                        ""
                    }

                    Column(modifier = GlanceModifier.padding(vertical = 3.dp)) {
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .cornerRadius(12.dp)
                                .background(rowBg)
                                .clickable(actionStartActivity<MainActivity>())
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (flagged) "⚠ ${card.metricType.shortName}" else card.metricType.shortName,
                                style = TextStyle(
                                    color = if (flagged) WidgetAmber else WidgetTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = GlanceModifier.defaultWeight(),
                                maxLines = 1
                            )
                            Text(
                                text = samVal,
                                style = TextStyle(
                                    color = if (card.samsung != null) WidgetTextPrimary else WidgetTextMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                modifier = GlanceModifier.width(84.dp),
                                maxLines = 1
                            )
                            Text(
                                text = gooVal,
                                style = TextStyle(
                                    color = if (card.google != null) WidgetTextPrimary else WidgetTextMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                modifier = GlanceModifier.width(84.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val app = context.applicationContext as? HealthPrismApp
        if (app != null) {
            app.syncCoordinator.syncRecent("MANUAL")
            HealthPrismWidget().updateAll(context)
        } else {
            ScheduleManager.enqueueManualSync(context)
        }
    }
}

class HealthPrismWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HealthPrismWidget()
}
