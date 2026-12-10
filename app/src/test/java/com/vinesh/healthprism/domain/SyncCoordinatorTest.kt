package com.vinesh.healthprism.domain

import com.vinesh.healthprism.data.db.AnomalyEventEntity
import com.vinesh.healthprism.data.db.DailyMetricEntity
import com.vinesh.healthprism.data.db.DiscoveredSourceEntity
import com.vinesh.healthprism.data.db.HealthPrismDao
import com.vinesh.healthprism.data.db.SyncLogEntity
import com.vinesh.healthprism.data.hc.HealthConnectDataSource
import com.vinesh.healthprism.data.hc.HealthConnectPermissions
import com.vinesh.healthprism.data.hc.RawDaySyncBundle
import com.vinesh.healthprism.data.prefs.PreferencesStore
import com.vinesh.healthprism.data.prefs.UserPreferences
import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SensitivityLevel
import com.vinesh.healthprism.domain.model.SourceBucket
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

class SyncCoordinatorTest {

    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun syncRecentPersistsMetricsDiscoveredSourcesAnomaliesAndLog() = runTest {
        val now = ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, zone)
        val today = now.toLocalDate()
        val fakeDao = InMemoryHealthPrismDao()
        val fakePrefs = InMemoryPreferencesStore()
        val fakeHc = FakeHealthConnectDataSource(
            granted = HealthConnectPermissions.metricReadPermissions,
            bundleProvider = { start, end ->
                RawDaySyncBundle(
                    metrics = listOf(
                        DailyMetric(today.toEpochDay(), MetricType.SPO2, SourceBucket.GOOGLE, 92.0),
                        DailyMetric(today.toEpochDay(), MetricType.STEPS, SourceBucket.SAMSUNG, 4200.0)
                    ),
                    overnightSleeps = listOf(
                        SleepSyncSignal(SourceBucket.SAMSUNG, now.minusMinutes(30).toInstant().toEpochMilli(), 420)
                    ),
                    discoveredPackages = setOf("com.sec.android.app.shealth", "com.withings.wiscale2"),
                    skippedRecordTypes = listOf("SkinTemperatureRecord")
                )
            }
        )

        val coordinator = SyncCoordinator(fakeHc, fakeDao, fakePrefs)
        val result = coordinator.syncRecent("HOURLY", now)

        assertTrue(result.success)
        assertEquals(2, result.recordsWritten)
        assertEquals(1, result.todayAnomalies.size)
        assertEquals(MetricType.SPO2, result.todayAnomalies.first().metricType)
        assertEquals(2, fakeDao.getMetricsInRange(today.minusDays(1).toEpochDay(), today.toEpochDay()).size)
        assertEquals(2, fakeDao.getDiscoveredSources().size)
        assertEquals("SUCCESS", fakeDao.getLatestSyncLog()?.status)
        assertEquals(today.minusDays(1) to today, fakeHc.queriedRanges.single())
    }

    @Test
    fun backfillUses180DaysWithHistoryPermissionAnd30DaysWithout() = runTest {
        val now = ZonedDateTime.of(2026, 12, 10, 8, 0, 0, 0, zone)
        val today = now.toLocalDate()

        // Case 1: With READ_HEALTH_DATA_HISTORY -> 180 days in 14-day chunks
        val hcWithHistory = FakeHealthConnectDataSource(
            granted = HealthConnectPermissions.allRequiredPermissions,
            bundleProvider = { _, _ -> RawDaySyncBundle(emptyList(), emptyList(), emptySet(), emptyList()) }
        )
        val prefs1 = InMemoryPreferencesStore()
        SyncCoordinator(hcWithHistory, InMemoryHealthPrismDao(), prefs1).backfillHistory(now)
        val earliest1 = hcWithHistory.queriedRanges.minOf { it.first }
        assertTrue(ChronoUnit.DAYS.between(earliest1, today) >= 175)
        assertTrue(prefs1.current().initialBackfillDone)

        // Case 2: Without READ_HEALTH_DATA_HISTORY -> degrades cleanly to 30 days
        val hcNoHistory = FakeHealthConnectDataSource(
            granted = HealthConnectPermissions.metricReadPermissions,
            bundleProvider = { _, _ -> RawDaySyncBundle(emptyList(), emptyList(), emptySet(), emptyList()) }
        )
        val prefs2 = InMemoryPreferencesStore()
        SyncCoordinator(hcNoHistory, InMemoryHealthPrismDao(), prefs2).backfillHistory(now)
        val earliest2 = hcNoHistory.queriedRanges.minOf { it.first }
        assertEquals(30L, ChronoUnit.DAYS.between(earliest2, today))
        assertTrue(prefs2.current().initialBackfillDone)
    }

    @Test
    fun reSyncDeletesStaleRowsWhenSourceOverrideChanges() = runTest {
        val now = ZonedDateTime.of(2026, 12, 10, 10, 0, 0, 0, zone)
        val today = now.toLocalDate()
        val fakeDao = InMemoryHealthPrismDao()
        val fakePrefs = InMemoryPreferencesStore()

        var emitGoogle = true
        val fakeHc = FakeHealthConnectDataSource(
            granted = HealthConnectPermissions.metricReadPermissions,
            bundleProvider = { _, _ ->
                val src = if (emitGoogle) SourceBucket.GOOGLE else SourceBucket.SAMSUNG
                RawDaySyncBundle(
                    metrics = listOf(DailyMetric(today.toEpochDay(), MetricType.STEPS, src, 5000.0)),
                    overnightSleeps = emptyList(),
                    discoveredPackages = setOf("com.fitbit.FitbitMobile"),
                    skippedRecordTypes = emptyList()
                )
            }
        )

        val coordinator = SyncCoordinator(fakeHc, fakeDao, fakePrefs)
        coordinator.syncRecent("MANUAL", now)
        assertEquals(1, fakeDao.getMetricsInRange(today.toEpochDay(), today.toEpochDay()).size)
        assertEquals(SourceBucket.GOOGLE.name, fakeDao.getMetricsInRange(today.toEpochDay(), today.toEpochDay()).single().source)

        // Remap source from GOOGLE -> SAMSUNG and re-sync: stale GOOGLE row MUST be gone
        emitGoogle = false
        coordinator.syncRecent("MANUAL", now)
        val after = fakeDao.getMetricsInRange(today.toEpochDay(), today.toEpochDay())
        assertEquals(1, after.size)
        assertEquals(SourceBucket.SAMSUNG.name, after.single().source)
    }
}

private class FakeHealthConnectDataSource(
    private val available: Boolean = true,
    private val granted: Set<String>,
    private val bundleProvider: (LocalDate, LocalDate) -> RawDaySyncBundle
) : HealthConnectDataSource {
    val queriedRanges = mutableListOf<Pair<LocalDate, LocalDate>>()
    override suspend fun isAvailable(): Boolean = available
    override suspend fun getGrantedPermissions(): Set<String> = granted
    override suspend fun readRangeAggregated(
        startDate: LocalDate,
        endDate: LocalDate,
        overrides: Map<String, SourceBucket>,
        zoneId: ZoneId
    ): RawDaySyncBundle {
        queriedRanges.add(startDate to endDate)
        return bundleProvider(startDate, endDate)
    }
}

private class InMemoryHealthPrismDao : HealthPrismDao {
    private val metrics = MutableStateFlow<List<DailyMetricEntity>>(emptyList())
    private val anomalies = MutableStateFlow<List<AnomalyEventEntity>>(emptyList())
    private val logs = MutableStateFlow<List<SyncLogEntity>>(emptyList())
    private val sources = MutableStateFlow<List<DiscoveredSourceEntity>>(emptyList())

    override suspend fun upsertMetrics(items: List<DailyMetricEntity>) {
        val map = metrics.value.associateBy { Triple(it.epochDay, it.metricType, it.source) }.toMutableMap()
        items.forEach { map[Triple(it.epochDay, it.metricType, it.source)] = it }
        metrics.value = map.values.toList()
    }

    override suspend fun deleteMetricsInRange(startEpochDay: Long, endEpochDay: Long) {
        metrics.value = metrics.value.filterNot { it.epochDay in startEpochDay..endEpochDay }
    }

    override fun observeMetricsInRange(startEpochDay: Long, endEpochDay: Long): Flow<List<DailyMetricEntity>> =
        metrics.map { list -> list.filter { it.epochDay in startEpochDay..endEpochDay } }

    override suspend fun getMetricsInRange(startEpochDay: Long, endEpochDay: Long): List<DailyMetricEntity> =
        metrics.value.filter { it.epochDay in startEpochDay..endEpochDay }

    override suspend fun getMetricHistoryForBaseline(
        metricType: String,
        source: String,
        startEpochDay: Long,
        endEpochDayExclusive: Long
    ): List<DailyMetricEntity> = metrics.value.filter {
        it.metricType == metricType && it.source == source &&
            it.epochDay >= startEpochDay && it.epochDay < endEpochDayExclusive
    }

    override suspend fun deleteAnomaliesForDay(epochDay: Long) {
        anomalies.value = anomalies.value.filterNot { it.epochDay == epochDay }
    }

    override suspend fun insertAnomalies(events: List<AnomalyEventEntity>) {
        anomalies.value = anomalies.value + events
    }

    override fun observeAnomaliesForDay(epochDay: Long): Flow<List<AnomalyEventEntity>> =
        anomalies.map { list -> list.filter { it.epochDay == epochDay && !it.dismissed } }

    override suspend fun getAnomaliesForDay(epochDay: Long): List<AnomalyEventEntity> =
        anomalies.value.filter { it.epochDay == epochDay && !it.dismissed }

    override fun observeAnomaliesInRange(startEpochDay: Long, endEpochDay: Long): Flow<List<AnomalyEventEntity>> =
        anomalies.map { list -> list.filter { it.epochDay in startEpochDay..endEpochDay && !it.dismissed } }

    override suspend fun insertSyncLog(log: SyncLogEntity) {
        logs.value = logs.value + log
    }

    override fun observeLatestSyncLog(): Flow<SyncLogEntity?> =
        logs.map { it.maxByOrNull { l -> l.timestampMs } }

    override suspend fun getLatestSyncLog(): SyncLogEntity? =
        logs.value.maxByOrNull { it.timestampMs }

    override suspend fun upsertDiscoveredSource(source: DiscoveredSourceEntity) {
        sources.value = sources.value.filterNot { it.packageName == source.packageName } + source
    }

    override fun observeDiscoveredSources(): Flow<List<DiscoveredSourceEntity>> = sources

    override suspend fun getDiscoveredSources(): List<DiscoveredSourceEntity> = sources.value
}

private class InMemoryPreferencesStore(initial: UserPreferences = UserPreferences()) : PreferencesStore {
    private val state = MutableStateFlow(initial)
    override val preferencesFlow: Flow<UserPreferences> = state
    override suspend fun setDashboardMetricEnabled(metric: MetricType, enabled: Boolean) {
        state.value = state.value.copy(dashboardMetrics = if (enabled) state.value.dashboardMetrics + metric else state.value.dashboardMetrics - metric)
    }
    override suspend fun setWidgetMetricEnabled(metric: MetricType, enabled: Boolean) {
        state.value = state.value.copy(widgetMetrics = if (enabled) state.value.widgetMetrics + metric else state.value.widgetMetrics - metric)
    }
    override suspend fun setMorningPingEnabled(enabled: Boolean) { state.value = state.value.copy(morningPingEnabled = enabled) }
    override suspend fun setMorningWindow(startMinutes: Int, endMinutes: Int) { state.value = state.value.copy(morningWindowStartMinutes = startMinutes, morningWindowEndMinutes = endMinutes) }
    override suspend fun setMorningSyncWaitMinutes(minutes: Int) { state.value = state.value.copy(morningSyncWaitMinutes = minutes) }
    override suspend fun setMorningFallbackMinutes(minutes: Int) { state.value = state.value.copy(morningFallbackMinutes = minutes) }
    override suspend fun markMorningPingSent(epochDay: Long) { state.value = state.value.copy(lastMorningPingEpochDay = epochDay, firstWakeDetectedAtMs = null, firstWakeDetectedEpochDay = null) }
    override suspend fun setFirstWakeDetected(epochDay: Long, timestampMs: Long) { state.value = state.value.copy(firstWakeDetectedEpochDay = epochDay, firstWakeDetectedAtMs = timestampMs) }
    override suspend fun clearFirstWakeDetected() { state.value = state.value.copy(firstWakeDetectedEpochDay = null, firstWakeDetectedAtMs = null) }
    override suspend fun setEveningPingEnabled(enabled: Boolean) { state.value = state.value.copy(eveningPingEnabled = enabled) }
    override suspend fun setEveningPingMinutes(minutes: Int) { state.value = state.value.copy(eveningPingMinutes = minutes) }
    override suspend fun markEveningPingSent(epochDay: Long) { state.value = state.value.copy(lastEveningPingEpochDay = epochDay) }
    override suspend fun setRefreshIntervalMinutes(minutes: Int) { state.value = state.value.copy(refreshIntervalMinutes = minutes) }
    override suspend fun setSensitivity(level: SensitivityLevel) { state.value = state.value.copy(sensitivity = level) }
    override suspend fun setInitialBackfillDone(done: Boolean) { state.value = state.value.copy(initialBackfillDone = done) }
    override suspend fun setSourceOverride(packageName: String, bucket: SourceBucket?) {
        val m = state.value.sourceOverrides.toMutableMap()
        if (bucket == null) m.remove(packageName) else m[packageName] = bucket
        state.value = state.value.copy(sourceOverrides = m)
    }
}
