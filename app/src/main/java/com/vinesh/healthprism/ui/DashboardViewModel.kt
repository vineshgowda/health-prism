package com.vinesh.healthprism.ui

import android.app.Application
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vinesh.healthprism.HealthPrismApp
import com.vinesh.healthprism.data.db.DiscoveredSourceEntity
import com.vinesh.healthprism.data.db.SyncLogEntity
import com.vinesh.healthprism.data.hc.HealthConnectPermissions
import com.vinesh.healthprism.data.prefs.UserPreferences
import com.vinesh.healthprism.domain.AggregationEngine
import com.vinesh.healthprism.domain.SourceClassifier
import com.vinesh.healthprism.domain.model.AnomalyAlert
import com.vinesh.healthprism.domain.model.MetricComparisonCard
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SensitivityLevel
import com.vinesh.healthprism.domain.model.SourceBucket
import com.vinesh.healthprism.domain.model.TimeRange
import com.vinesh.healthprism.worker.PingNotificationBuilder
import com.vinesh.healthprism.worker.ScheduleManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class PermissionStatus(
    val hcAvailable: Boolean = true,
    val grantedMetricCount: Int = 0,
    val totalMetricCount: Int = HealthConnectPermissions.metricReadPermissions.size,
    val backgroundGranted: Boolean = false,
    val historyGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false
) {
    val hasAnyMetrics: Boolean get() = grantedMetricCount > 0
    val allCoreGranted: Boolean get() = hcAvailable && grantedMetricCount == totalMetricCount && backgroundGranted
}

data class DashboardUiState(
    val timeRange: TimeRange = TimeRange.DAY,
    val anchorDate: LocalDate = LocalDate.now(),
    val rangeLabel: String = "",
    val isToday: Boolean = true,
    val cards: List<MetricComparisonCard> = emptyList(),
    val anomalies: List<AnomalyAlert> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val permissionStatus: PermissionStatus = PermissionStatus(),
    val latestSync: SyncLogEntity? = null,
    val discoveredSources: List<DiscoveredSourceEntity> = emptyList(),
    val unmappedSourceCount: Int = 0,
    val isSyncing: Boolean = false,
    val toastMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as HealthPrismApp
    private val dao = app.database.dao()
    private val prefs = app.preferences

    private val selectedRange = MutableStateFlow(TimeRange.DAY)
    private val anchorDate = MutableStateFlow(LocalDate.now())
    private val permissionStatus = MutableStateFlow(PermissionStatus())
    private val isSyncing = MutableStateFlow(false)
    private val toastMessage = MutableStateFlow<String?>(null)

    private val rangePairFlow = combine(selectedRange, anchorDate) { range, anchor ->
        Triple(range, anchor, AggregationEngine.dateRangeFor(anchor, range))
    }

    private val metricsFlow = rangePairFlow.flatMapLatest { (range, _, bounds) ->
        val queryStart = if (range == TimeRange.DAY) bounds.first.minusDays(5) else bounds.first
        dao.observeMetricsInRange(queryStart.toEpochDay(), bounds.second.toEpochDay())
    }

    private val anomaliesFlow = rangePairFlow.flatMapLatest { (_, _, bounds) ->
        dao.observeAnomaliesInRange(bounds.first.toEpochDay(), bounds.second.toEpochDay())
    }

    private val baseDataFlow = combine(
        rangePairFlow,
        metricsFlow,
        anomaliesFlow,
        prefs.preferencesFlow,
        dao.observeLatestSyncLog()
    ) { rangeTriple, metricEntities, anomalyEntities, userPrefs, latestSync ->
        val (range, anchor, bounds) = rangeTriple
        val metrics = metricEntities.mapNotNull { it.toDomain() }
        val anomalies = anomalyEntities.mapNotNull { it.toDomain() }
        val cards = AggregationEngine.buildComparisons(
            metrics = metrics,
            enabledMetrics = userPrefs.dashboardMetrics,
            rangeStart = bounds.first,
            rangeEnd = bounds.second,
            range = range,
            anomalies = anomalies
        )
        DashboardUiState(
            timeRange = range,
            anchorDate = anchor,
            rangeLabel = formatRangeLabel(range, anchor, bounds.first, bounds.second),
            isToday = anchor == LocalDate.now(),
            cards = cards,
            anomalies = anomalies,
            preferences = userPrefs,
            latestSync = latestSync
        )
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        baseDataFlow,
        permissionStatus,
        dao.observeDiscoveredSources(),
        isSyncing,
        toastMessage
    ) { base, perms, sources, syncing, toast ->
        val unmappedCount = sources.count { src ->
            SourceClassifier.classify(src.packageName, base.preferences.sourceOverrides) == SourceBucket.OTHER
        }
        base.copy(
            permissionStatus = perms,
            discoveredSources = sources,
            unmappedSourceCount = unmappedCount,
            isSyncing = syncing,
            toastMessage = toast
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    init {
        refreshPermissionsAndSyncIfReady()
    }

    fun refreshPermissionsAndSyncIfReady() {
        viewModelScope.launch {
            val available = app.healthConnectReader.isAvailable()
            val granted = if (available) app.healthConnectReader.getGrantedPermissions() else emptySet()
            val metricCount = HealthConnectPermissions.metricReadPermissions.count { it in granted }
            val pm = app.getSystemService(PowerManager::class.java)
            val unrestricted = pm?.isIgnoringBatteryOptimizations(app.packageName) ?: false

            permissionStatus.value = PermissionStatus(
                hcAvailable = available,
                grantedMetricCount = metricCount,
                totalMetricCount = HealthConnectPermissions.metricReadPermissions.size,
                backgroundGranted = HealthConnectPermissions.backgroundReadPermission in granted,
                historyGranted = HealthConnectPermissions.historyReadPermission in granted,
                batteryUnrestricted = unrestricted
            )

            if (available && metricCount > 0) {
                val p = prefs.current()
                if (!p.initialBackfillDone) {
                    ScheduleManager.enqueueHistoryBackfill(app)
                }
                syncNow("MANUAL")
            }
        }
    }

    fun syncNow(trigger: String = "MANUAL") {
        if (isSyncing.value) return
        viewModelScope.launch {
            isSyncing.value = true
            try {
                val res = app.syncCoordinator.syncRecent(trigger, ZonedDateTime.now())
                if (!res.success && res.error != null) {
                    toastMessage.value = "Sync note: ${res.error}"
                }
            } finally {
                isSyncing.value = false
            }
        }
    }

    fun triggerBackfill() {
        viewModelScope.launch {
            isSyncing.value = true
            try {
                val res = app.syncCoordinator.backfillHistory(ZonedDateTime.now())
                toastMessage.value = if (res.success) {
                    "Backfilled ${res.recordsWritten} daily summaries"
                } else {
                    "Backfill failed: ${res.error ?: "unknown"}"
                }
            } finally {
                isSyncing.value = false
            }
        }
    }

    fun selectRange(range: TimeRange) {
        selectedRange.value = range
        anchorDate.value = LocalDate.now()
    }

    fun stepDate(direction: Int) {
        val current = anchorDate.value
        val next = when (selectedRange.value) {
            TimeRange.DAY -> current.plusDays(direction.toLong())
            TimeRange.WEEK -> current.plusWeeks(direction.toLong())
            TimeRange.MONTH -> current.plusMonths(direction.toLong())
        }
        val today = LocalDate.now()
        anchorDate.value = if (next.isAfter(today)) today else next
    }

    fun jumpToToday() {
        anchorDate.value = LocalDate.now()
    }

    fun toggleDashboardMetric(metric: MetricType, enabled: Boolean) {
        viewModelScope.launch { prefs.setDashboardMetricEnabled(metric, enabled) }
    }

    fun toggleWidgetMetric(metric: MetricType, enabled: Boolean) {
        viewModelScope.launch {
            prefs.setWidgetMetricEnabled(metric, enabled)
            app.widgetUpdater?.invoke()
        }
    }

    fun setMorningPingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setMorningPingEnabled(enabled)
            ScheduleManager.scheduleMorningProbe(app, prefs.current())
        }
    }

    fun setMorningWindow(startMin: Int, endMin: Int) {
        viewModelScope.launch {
            prefs.setMorningWindow(startMin, endMin)
            ScheduleManager.scheduleMorningProbe(app, prefs.current())
        }
    }

    fun setMorningSyncWait(minutes: Int) {
        viewModelScope.launch { prefs.setMorningSyncWaitMinutes(minutes) }
    }

    fun setMorningFallback(minutes: Int) {
        viewModelScope.launch { prefs.setMorningFallbackMinutes(minutes) }
    }

    fun setEveningPingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setEveningPingEnabled(enabled)
            ScheduleManager.scheduleEveningPing(app, prefs.current())
        }
    }

    fun setEveningPingTime(minutes: Int) {
        viewModelScope.launch {
            prefs.setEveningPingMinutes(minutes)
            ScheduleManager.scheduleEveningPing(app, prefs.current())
        }
    }

    fun setRefreshInterval(minutes: Int) {
        viewModelScope.launch {
            prefs.setRefreshIntervalMinutes(minutes)
            ScheduleManager.scheduleHourlySync(app, minutes)
        }
    }

    fun setSensitivity(level: SensitivityLevel) {
        viewModelScope.launch {
            prefs.setSensitivity(level)
            syncNow("MANUAL")
        }
    }

    fun setSourceOverride(packageName: String, bucket: SourceBucket?) {
        viewModelScope.launch {
            prefs.setSourceOverride(packageName, bucket)
            triggerBackfill()
        }
    }

    fun sendTestMorningPing() {
        viewModelScope.launch {
            val today = LocalDate.now()
            val todayMetrics = dao.getMetricsInRange(today.toEpochDay(), today.toEpochDay()).mapNotNull { it.toDomain() }
            val anomalies = dao.getAnomaliesForDay(today.toEpochDay()).mapNotNull { it.toDomain() }
            val cards = AggregationEngine.buildComparisons(
                metrics = todayMetrics,
                enabledMetrics = prefs.current().dashboardMetrics,
                rangeStart = today,
                rangeEnd = today,
                range = TimeRange.DAY,
                anomalies = anomalies
            )
            PingNotificationBuilder.postMorningPing(app, PingNotificationBuilder.buildMorningContent(cards, anomalies))
            toastMessage.value = "Sent test Morning Ping (overnight metrics only)"
        }
    }

    fun sendTestEveningPing() {
        viewModelScope.launch {
            val today = LocalDate.now()
            val todayMetrics = dao.getMetricsInRange(today.toEpochDay(), today.toEpochDay()).mapNotNull { it.toDomain() }
            val anomalies = dao.getAnomaliesForDay(today.toEpochDay()).mapNotNull { it.toDomain() }
            val cards = AggregationEngine.buildComparisons(
                metrics = todayMetrics,
                enabledMetrics = prefs.current().dashboardMetrics,
                rangeStart = today,
                rangeEnd = today,
                range = TimeRange.DAY,
                anomalies = anomalies
            )
            PingNotificationBuilder.postEveningPing(app, PingNotificationBuilder.buildEveningContent(cards, anomalies))
            toastMessage.value = "Sent test Evening Ping (daytime metrics only)"
        }
    }

    fun clearToast() {
        toastMessage.value = null
    }

    private fun formatRangeLabel(range: TimeRange, anchor: LocalDate, start: LocalDate, end: LocalDate): String = when (range) {
        TimeRange.DAY -> {
            val fmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
            if (anchor == LocalDate.now()) "Today · ${anchor.format(fmt)}" else anchor.format(fmt)
        }
        TimeRange.WEEK -> {
            val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
            "${start.format(fmt)} – ${end.format(fmt)}"
        }
        TimeRange.MONTH -> anchor.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
    }
}
