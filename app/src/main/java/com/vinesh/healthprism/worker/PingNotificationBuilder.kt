package com.vinesh.healthprism.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.vinesh.healthprism.MainActivity
import com.vinesh.healthprism.R
import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.MetricComparisonCard
import com.vinesh.healthprism.domain.model.MetricContext

data class PingContent(
    val title: String,
    val summaryLine: String,
    val lines: List<String>,
    val hasAbnormalities: Boolean
)

object PingNotificationBuilder {

    const val CHANNEL_MORNING = "health_prism_morning"
    const val CHANNEL_EVENING = "health_prism_evening"
    private const val MORNING_NOTI_ID = 4101
    private const val EVENING_NOTI_ID = 4102

    fun buildMorningContent(
        cards: List<MetricComparisonCard>,
        anomalies: List<AnomalyAlert>
    ): PingContent = buildContextContent(
        contextType = MetricContext.MORNING,
        defaultTitle = "Good morning · Overnight Recovery",
        alertTitlePrefix = "Morning Health Alert",
        emptyFallback = "Overnight sync completed — tap to inspect.",
        cards = cards,
        anomalies = anomalies
    )

    fun buildEveningContent(
        cards: List<MetricComparisonCard>,
        anomalies: List<AnomalyAlert>
    ): PingContent = buildContextContent(
        contextType = MetricContext.EVENING,
        defaultTitle = "Evening Health Summary",
        alertTitlePrefix = "Evening Health Alert",
        emptyFallback = "Today's activity summary ready — tap to inspect.",
        cards = cards,
        anomalies = anomalies
    )

    private fun buildContextContent(
        contextType: MetricContext,
        defaultTitle: String,
        alertTitlePrefix: String,
        emptyFallback: String,
        cards: List<MetricComparisonCard>,
        anomalies: List<AnomalyAlert>
    ): PingContent {
        val contextCards = cards
            .filter { it.metricType.context == contextType }
            .filter { it.samsung != null || it.google != null }

        val contextAnomalies = anomalies.filter { it.metricType.context == contextType }
        val lines = mutableListOf<String>()

        for (alert in contextAnomalies) {
            lines.add("⚠ ${alert.title}: ${alert.detail}")
        }

        for (card in contextCards) {
            val samText = card.samsung?.let { card.metricType.formatValue(it.primary, it.secondary) } ?: "—"
            val gooText = card.google?.let { card.metricType.formatValue(it.primary, it.secondary) } ?: "—"
            when {
                card.showSamsungColumn && card.showGoogleColumn ->
                    lines.add("${card.metricType.shortName}: Sam $samText | Goo $gooText")
                card.showSamsungColumn ->
                    lines.add("${card.metricType.shortName}: Sam $samText")
                else ->
                    lines.add("${card.metricType.shortName}: Goo $gooText")
            }
        }

        val hasAbnormalities = contextAnomalies.isNotEmpty()
        val title = if (hasAbnormalities) {
            "$alertTitlePrefix (${contextAnomalies.size} flagged)"
        } else {
            defaultTitle
        }

        val summary = lines.firstOrNull() ?: emptyFallback
        return PingContent(
            title = title,
            summaryLine = summary,
            lines = lines.ifEmpty { listOf(emptyFallback) },
            hasAbnormalities = hasAbnormalities
        )
    }

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_MORNING) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_MORNING,
                    "Morning Wake-Up Briefing",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Overnight recovery metrics (Sleep, HRV, Resting HR, SpO₂, Skin Temp) after you wake up"
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_EVENING) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_EVENING,
                    "Evening Activity Summary",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Daytime activity and vitals summary (Steps, Calories, Workouts, Daytime HR)"
                }
            )
        }
    }

    fun postMorningPing(context: Context, content: PingContent) {
        postNotification(context, CHANNEL_MORNING, MORNING_NOTI_ID, content)
    }

    fun postEveningPing(context: Context, content: PingContent) {
        postNotification(context, CHANNEL_EVENING, EVENING_NOTI_ID, content)
    }

    private fun postNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        content: PingContent
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val inbox = NotificationCompat.InboxStyle().setBigContentTitle(content.title)
        content.lines.take(8).forEach { inbox.addLine(it) }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_health_prism)
            .setContentTitle(content.title)
            .setContentText(content.summaryLine)
            .setStyle(inbox)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setColor(if (content.hasAbnormalities) 0xFFF59E0B.toInt() else 0xFF38BDF8.toInt())
            .setPriority(if (content.hasAbnormalities) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)

        nm.notify(notificationId, builder.build())
    }
}
