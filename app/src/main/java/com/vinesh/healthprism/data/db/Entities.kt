package com.vinesh.healthprism.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.AnomalyReasonType
import com.vinesh.healthprism.domain.model.AnomalySeverity
import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SourceBucket

@Entity(
    tableName = "daily_metric_summaries",
    primaryKeys = ["epochDay", "metricType", "source"]
)
data class DailyMetricEntity(
    val epochDay: Long,
    val metricType: String,
    val source: String,
    val primaryValue: Double,
    val secondaryValue: Double? = null,
    val minValue: Double? = null,
    val maxValue: Double? = null,
    val sampleCount: Int = 1,
    val metadataJson: String? = null,
    val sourceUpdatedAtMs: Long = 0L,
    val syncedAtMs: Long = 0L
) {
    fun toDomain(): DailyMetric? {
        val type = runCatching { MetricType.valueOf(metricType) }.getOrNull() ?: return null
        val src = runCatching { SourceBucket.valueOf(source) }.getOrNull() ?: return null
        return DailyMetric(
            epochDay = epochDay,
            metricType = type,
            source = src,
            primaryValue = primaryValue,
            secondaryValue = secondaryValue,
            minValue = minValue,
            maxValue = maxValue,
            sampleCount = sampleCount,
            metadataJson = metadataJson,
            sourceUpdatedAtMs = sourceUpdatedAtMs
        )
    }

    companion object {
        fun fromDomain(metric: DailyMetric, syncedAtMs: Long): DailyMetricEntity = DailyMetricEntity(
            epochDay = metric.epochDay,
            metricType = metric.metricType.name,
            source = metric.source.name,
            primaryValue = metric.primaryValue,
            secondaryValue = metric.secondaryValue,
            minValue = metric.minValue,
            maxValue = metric.maxValue,
            sampleCount = metric.sampleCount,
            metadataJson = metric.metadataJson,
            sourceUpdatedAtMs = metric.sourceUpdatedAtMs,
            syncedAtMs = syncedAtMs
        )
    }
}

@Entity(tableName = "anomaly_events")
data class AnomalyEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val metricType: String,
    val source: String,
    val severity: String,
    val reasonType: String,
    val title: String,
    val detail: String,
    val observedValue: Double,
    val baselineMean: Double? = null,
    val createdAtMs: Long = 0L,
    val dismissed: Boolean = false
) {
    fun toDomain(): AnomalyAlert? {
        val type = runCatching { MetricType.valueOf(metricType) }.getOrNull() ?: return null
        val src = runCatching { SourceBucket.valueOf(source) }.getOrNull() ?: return null
        val sev = runCatching { AnomalySeverity.valueOf(severity) }.getOrNull() ?: return null
        val reason = runCatching { AnomalyReasonType.valueOf(reasonType) }.getOrNull() ?: return null
        return AnomalyAlert(
            epochDay = epochDay,
            metricType = type,
            source = src,
            severity = sev,
            reasonType = reason,
            title = title,
            detail = detail,
            observedValue = observedValue,
            baselineMean = baselineMean
        )
    }

    companion object {
        fun fromDomain(alert: AnomalyAlert, createdAtMs: Long): AnomalyEventEntity = AnomalyEventEntity(
            epochDay = alert.epochDay,
            metricType = alert.metricType.name,
            source = alert.source.name,
            severity = alert.severity.name,
            reasonType = alert.reasonType.name,
            title = alert.title,
            detail = alert.detail,
            observedValue = alert.observedValue,
            baselineMean = alert.baselineMean,
            createdAtMs = createdAtMs,
            dismissed = false
        )
    }
}

@Entity(tableName = "sync_history")
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val trigger: String,
    val recordsProcessed: Int,
    val status: String,
    val errorMessage: String? = null
)

@Entity(tableName = "discovered_sources")
data class DiscoveredSourceEntity(
    @PrimaryKey val packageName: String,
    val lastSeenAtMs: Long
)
