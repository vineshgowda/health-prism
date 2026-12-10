package com.vinesh.healthprism.domain

import com.vinesh.healthprism.data.db.AnomalyEventEntity
import com.vinesh.healthprism.data.db.DailyMetricEntity
import com.vinesh.healthprism.data.db.DiscoveredSourceEntity
import com.vinesh.healthprism.data.db.HealthPrismDao
import com.vinesh.healthprism.data.db.SyncLogEntity
import com.vinesh.healthprism.data.hc.HealthConnectDataSource
import com.vinesh.healthprism.data.hc.HealthConnectPermissions
import com.vinesh.healthprism.data.prefs.PreferencesStore
import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.DailyMetric
import java.time.ZonedDateTime

data class SyncResult(
    val success: Boolean,
    val recordsWritten: Int,
    val todayAnomalies: List<AnomalyAlert>,
    val todayOvernightSleeps: List<SleepSyncSignal>,
    val error: String? = null
)

class SyncCoordinator(
    private val dataSource: HealthConnectDataSource,
    private val dao: HealthPrismDao,
    private val prefs: PreferencesStore,
    private val onSyncComplete: (suspend () -> Unit)? = null
) {

    suspend fun syncRecent(
        trigger: String,
        now: ZonedDateTime = ZonedDateTime.now()
    ): SyncResult {
        val nowMs = now.toInstant().toEpochMilli()
        val today = now.toLocalDate()
        val yesterday = today.minusDays(1)
        val userPrefs = prefs.current()

        return try {
            if (!dataSource.isAvailable()) {
                dao.insertSyncLog(SyncLogEntity(timestampMs = nowMs, trigger = trigger, recordsProcessed = 0, status = "UNAVAILABLE", errorMessage = "Health Connect not available"))
                return SyncResult(false, 0, emptyList(), emptyList(), "Health Connect not available")
            }

            val bundle = dataSource.readRangeAggregated(
                startDate = yesterday,
                endDate = today,
                overrides = userPrefs.sourceOverrides,
                zoneId = now.zone
            )

            dao.replaceMetricsInRange(
                startEpochDay = yesterday.toEpochDay(),
                endEpochDay = today.toEpochDay(),
                items = bundle.metrics.map { DailyMetricEntity.fromDomain(it, nowMs) }
            )
            bundle.discoveredPackages.forEach { pkg ->
                dao.upsertDiscoveredSource(DiscoveredSourceEntity(pkg, nowMs))
            }

            val todayEpoch = today.toEpochDay()
            val todayMetrics = dao.getMetricsInRange(todayEpoch, todayEpoch).mapNotNull { it.toDomain() }
            val alerts = evaluateAndPersistAnomalies(todayEpoch, todayMetrics, userPrefs.sensitivity, nowMs)

            dao.insertSyncLog(
                SyncLogEntity(
                    timestampMs = nowMs,
                    trigger = trigger,
                    recordsProcessed = bundle.metrics.size,
                    status = "SUCCESS",
                    errorMessage = bundle.skippedRecordTypes.takeIf { it.isNotEmpty() }?.joinToString(", ")
                )
            )

            onSyncComplete?.invoke()

            SyncResult(
                success = true,
                recordsWritten = bundle.metrics.size,
                todayAnomalies = alerts,
                todayOvernightSleeps = bundle.overnightSleeps
            )
        } catch (t: Throwable) {
            dao.insertSyncLog(
                SyncLogEntity(
                    timestampMs = nowMs,
                    trigger = trigger,
                    recordsProcessed = 0,
                    status = "ERROR",
                    errorMessage = t.message
                )
            )
            SyncResult(false, 0, emptyList(), emptyList(), t.message)
        }
    }

    suspend fun backfillHistory(now: ZonedDateTime = ZonedDateTime.now()): SyncResult {
        val nowMs = now.toInstant().toEpochMilli()
        val today = now.toLocalDate()
        val userPrefs = prefs.current()

        return try {
            if (!dataSource.isAvailable()) {
                return SyncResult(false, 0, emptyList(), emptyList(), "Health Connect not available")
            }

            val granted = dataSource.getGrantedPermissions()
            val hasHistory = HealthConnectPermissions.historyReadPermission in granted
            val totalDaysBack = if (hasHistory) 180L else 30L
            val earliestDate = today.minusDays(totalDaysBack)

            var totalWritten = 0
            var cursorEnd = today
            while (!cursorEnd.isBefore(earliestDate)) {
                val candidateStart = cursorEnd.minusDays(13)
                val chunkStart = if (candidateStart.isBefore(earliestDate)) earliestDate else candidateStart
                val bundle = dataSource.readRangeAggregated(
                    startDate = chunkStart,
                    endDate = cursorEnd,
                    overrides = userPrefs.sourceOverrides,
                    zoneId = now.zone
                )
                dao.replaceMetricsInRange(
                    startEpochDay = chunkStart.toEpochDay(),
                    endEpochDay = cursorEnd.toEpochDay(),
                    items = bundle.metrics.map { DailyMetricEntity.fromDomain(it, nowMs) }
                )
                totalWritten += bundle.metrics.size
                bundle.discoveredPackages.forEach { pkg ->
                    dao.upsertDiscoveredSource(DiscoveredSourceEntity(pkg, nowMs))
                }
                cursorEnd = chunkStart.minusDays(1)
            }

            val todayEpoch = today.toEpochDay()
            val todayMetrics = dao.getMetricsInRange(todayEpoch, todayEpoch).mapNotNull { it.toDomain() }
            val alerts = evaluateAndPersistAnomalies(todayEpoch, todayMetrics, userPrefs.sensitivity, nowMs)

            prefs.setInitialBackfillDone(true)
            dao.insertSyncLog(
                SyncLogEntity(
                    timestampMs = nowMs,
                    trigger = "BACKFILL",
                    recordsProcessed = totalWritten,
                    status = "SUCCESS"
                )
            )
            onSyncComplete?.invoke()

            SyncResult(true, totalWritten, alerts, emptyList())
        } catch (t: Throwable) {
            dao.insertSyncLog(
                SyncLogEntity(
                    timestampMs = nowMs,
                    trigger = "BACKFILL",
                    recordsProcessed = 0,
                    status = "ERROR",
                    errorMessage = t.message
                )
            )
            SyncResult(false, 0, emptyList(), emptyList(), t.message)
        }
    }

    private suspend fun evaluateAndPersistAnomalies(
        todayEpoch: Long,
        todayMetrics: List<DailyMetric>,
        sensitivity: com.vinesh.healthprism.domain.model.SensitivityLevel,
        nowMs: Long
    ): List<AnomalyAlert> {
        val historyStart = todayEpoch - 30L
        val primaryHistoryCache = mutableMapOf<Pair<String, String>, List<Double>>()
        val secondaryHistoryCache = mutableMapOf<Pair<String, String>, List<Double>>()

        for (m in todayMetrics) {
            val key = m.metricType.name to m.source.name
            if (key !in primaryHistoryCache) {
                val rows = dao.getMetricHistoryForBaseline(
                    metricType = m.metricType.name,
                    source = m.source.name,
                    startEpochDay = historyStart,
                    endEpochDayExclusive = todayEpoch
                )
                primaryHistoryCache[key] = rows.map { it.primaryValue }
                secondaryHistoryCache[key] = rows.mapNotNull { it.secondaryValue }
            }
        }

        val alerts = AnomalyDetector.detectForDay(
            epochDay = todayEpoch,
            todayMetrics = todayMetrics,
            historyProvider = { type, src -> primaryHistoryCache[type.name to src.name].orEmpty() },
            secondaryHistoryProvider = { type, src -> secondaryHistoryCache[type.name to src.name].orEmpty() },
            sensitivity = sensitivity
        )

        dao.replaceAnomaliesForDay(
            epochDay = todayEpoch,
            events = alerts.map { AnomalyEventEntity.fromDomain(it, nowMs) }
        )
        return alerts
    }
}
