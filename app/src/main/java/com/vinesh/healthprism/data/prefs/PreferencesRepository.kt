package com.vinesh.healthprism.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SensitivityLevel
import com.vinesh.healthprism.domain.model.SourceBucket
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.healthPrismDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "health_prism_prefs"
)

data class UserPreferences(
    val dashboardMetrics: Set<MetricType> = MetricType.entries.toSet(),
    val widgetMetrics: Set<MetricType> = MetricType.defaultWidgetMetrics(),
    val morningPingEnabled: Boolean = true,
    val morningWindowStartMinutes: Int = 5 * 60,       // 05:00
    val morningWindowEndMinutes: Int = 11 * 60 + 30,   // 11:30
    val morningSyncWaitMinutes: Int = 20,
    val morningFallbackMinutes: Int = 9 * 60 + 30,     // 09:30
    val lastMorningPingEpochDay: Long? = null,
    val firstWakeDetectedEpochDay: Long? = null,
    val firstWakeDetectedAtMs: Long? = null,
    val eveningPingEnabled: Boolean = true,
    val eveningPingMinutes: Int = 22 * 60,             // 22:00 (10:00 PM)
    val lastEveningPingEpochDay: Long? = null,
    val refreshIntervalMinutes: Int = 60,
    val sensitivity: SensitivityLevel = SensitivityLevel.STANDARD,
    val initialBackfillDone: Boolean = false,
    val sourceOverrides: Map<String, SourceBucket> = emptyMap()
)

interface PreferencesStore {
    val preferencesFlow: Flow<UserPreferences>
    suspend fun current(): UserPreferences = preferencesFlow.first()
    suspend fun setDashboardMetricEnabled(metric: MetricType, enabled: Boolean)
    suspend fun setWidgetMetricEnabled(metric: MetricType, enabled: Boolean)
    suspend fun setMorningPingEnabled(enabled: Boolean)
    suspend fun setMorningWindow(startMinutes: Int, endMinutes: Int)
    suspend fun setMorningSyncWaitMinutes(minutes: Int)
    suspend fun setMorningFallbackMinutes(minutes: Int)
    suspend fun markMorningPingSent(epochDay: Long)
    suspend fun setFirstWakeDetected(epochDay: Long, timestampMs: Long)
    suspend fun clearFirstWakeDetected()
    suspend fun setEveningPingEnabled(enabled: Boolean)
    suspend fun setEveningPingMinutes(minutes: Int)
    suspend fun markEveningPingSent(epochDay: Long)
    suspend fun setRefreshIntervalMinutes(minutes: Int)
    suspend fun setSensitivity(level: SensitivityLevel)
    suspend fun setInitialBackfillDone(done: Boolean)
    suspend fun setSourceOverride(packageName: String, bucket: SourceBucket?)
}

class PreferencesRepository(private val context: Context) : PreferencesStore {

    private object Keys {
        val DASHBOARD_METRICS = stringSetPreferencesKey("dashboard_metrics")
        val WIDGET_METRICS = stringSetPreferencesKey("widget_metrics")
        val MORNING_PING_ENABLED = booleanPreferencesKey("morning_ping_enabled")
        val MORNING_WINDOW_START = intPreferencesKey("morning_window_start_min")
        val MORNING_WINDOW_END = intPreferencesKey("morning_window_end_min")
        val MORNING_SYNC_WAIT = intPreferencesKey("morning_sync_wait_min")
        val MORNING_FALLBACK = intPreferencesKey("morning_fallback_min")
        val LAST_MORNING_PING_DAY = longPreferencesKey("last_morning_ping_day")
        val FIRST_WAKE_DAY = longPreferencesKey("first_wake_day")
        val FIRST_WAKE_MS = longPreferencesKey("first_wake_ms")
        val EVENING_PING_ENABLED = booleanPreferencesKey("evening_ping_enabled")
        val EVENING_PING_MIN = intPreferencesKey("evening_ping_min")
        val LAST_EVENING_PING_DAY = longPreferencesKey("last_evening_ping_day")
        val REFRESH_INTERVAL = intPreferencesKey("refresh_interval_min")
        val SENSITIVITY = stringPreferencesKey("sensitivity")
        val INITIAL_BACKFILL_DONE = booleanPreferencesKey("initial_backfill_done")
        val SOURCE_OVERRIDES = stringSetPreferencesKey("source_overrides")
    }

    override val preferencesFlow: Flow<UserPreferences> =
        context.healthPrismDataStore.data.map { p ->
            val dash = p[Keys.DASHBOARD_METRICS]
                ?.mapNotNull { runCatching { MetricType.valueOf(it) }.getOrNull() }
                ?.toSet()
                ?: MetricType.entries.toSet()

            val widget = p[Keys.WIDGET_METRICS]
                ?.mapNotNull { runCatching { MetricType.valueOf(it) }.getOrNull() }
                ?.toSet()
                ?: MetricType.defaultWidgetMetrics()

            val sens = p[Keys.SENSITIVITY]
                ?.let { runCatching { SensitivityLevel.valueOf(it) }.getOrNull() }
                ?: SensitivityLevel.STANDARD

            val overrides = p[Keys.SOURCE_OVERRIDES]
                ?.mapNotNull { entry ->
                    val idx = entry.indexOf('|')
                    if (idx <= 0 || idx >= entry.lastIndex) return@mapNotNull null
                    val pkg = entry.substring(0, idx)
                    val bucket = runCatching { SourceBucket.valueOf(entry.substring(idx + 1)) }.getOrNull()
                        ?: return@mapNotNull null
                    pkg to bucket
                }
                ?.toMap()
                ?: emptyMap()

            UserPreferences(
                dashboardMetrics = dash,
                widgetMetrics = widget,
                morningPingEnabled = p[Keys.MORNING_PING_ENABLED] ?: true,
                morningWindowStartMinutes = p[Keys.MORNING_WINDOW_START] ?: (5 * 60),
                morningWindowEndMinutes = p[Keys.MORNING_WINDOW_END] ?: (11 * 60 + 30),
                morningSyncWaitMinutes = p[Keys.MORNING_SYNC_WAIT] ?: 20,
                morningFallbackMinutes = p[Keys.MORNING_FALLBACK] ?: (9 * 60 + 30),
                lastMorningPingEpochDay = p[Keys.LAST_MORNING_PING_DAY],
                firstWakeDetectedEpochDay = p[Keys.FIRST_WAKE_DAY],
                firstWakeDetectedAtMs = p[Keys.FIRST_WAKE_MS],
                eveningPingEnabled = p[Keys.EVENING_PING_ENABLED] ?: true,
                eveningPingMinutes = p[Keys.EVENING_PING_MIN] ?: (22 * 60),
                lastEveningPingEpochDay = p[Keys.LAST_EVENING_PING_DAY],
                refreshIntervalMinutes = p[Keys.REFRESH_INTERVAL] ?: 60,
                sensitivity = sens,
                initialBackfillDone = p[Keys.INITIAL_BACKFILL_DONE] ?: false,
                sourceOverrides = overrides
            )
        }

    override suspend fun setDashboardMetricEnabled(metric: MetricType, enabled: Boolean) {
        context.healthPrismDataStore.edit { p ->
            val current = p[Keys.DASHBOARD_METRICS]?.toMutableSet()
                ?: MetricType.entries.map { it.name }.toMutableSet()
            if (enabled) current.add(metric.name) else current.remove(metric.name)
            p[Keys.DASHBOARD_METRICS] = current
        }
    }

    override suspend fun setWidgetMetricEnabled(metric: MetricType, enabled: Boolean) {
        context.healthPrismDataStore.edit { p ->
            val current = p[Keys.WIDGET_METRICS]?.toMutableSet()
                ?: MetricType.defaultWidgetMetrics().map { it.name }.toMutableSet()
            if (enabled) current.add(metric.name) else current.remove(metric.name)
            p[Keys.WIDGET_METRICS] = current
        }
    }

    override suspend fun setMorningPingEnabled(enabled: Boolean) {
        context.healthPrismDataStore.edit { it[Keys.MORNING_PING_ENABLED] = enabled }
    }

    override suspend fun setMorningWindow(startMinutes: Int, endMinutes: Int) {
        context.healthPrismDataStore.edit {
            it[Keys.MORNING_WINDOW_START] = startMinutes
            it[Keys.MORNING_WINDOW_END] = endMinutes
        }
    }

    override suspend fun setMorningSyncWaitMinutes(minutes: Int) {
        context.healthPrismDataStore.edit { it[Keys.MORNING_SYNC_WAIT] = minutes }
    }

    override suspend fun setMorningFallbackMinutes(minutes: Int) {
        context.healthPrismDataStore.edit { it[Keys.MORNING_FALLBACK] = minutes }
    }

    override suspend fun markMorningPingSent(epochDay: Long) {
        context.healthPrismDataStore.edit {
            it[Keys.LAST_MORNING_PING_DAY] = epochDay
            it.remove(Keys.FIRST_WAKE_DAY)
            it.remove(Keys.FIRST_WAKE_MS)
        }
    }

    override suspend fun setFirstWakeDetected(epochDay: Long, timestampMs: Long) {
        context.healthPrismDataStore.edit {
            it[Keys.FIRST_WAKE_DAY] = epochDay
            it[Keys.FIRST_WAKE_MS] = timestampMs
        }
    }

    override suspend fun clearFirstWakeDetected() {
        context.healthPrismDataStore.edit {
            it.remove(Keys.FIRST_WAKE_DAY)
            it.remove(Keys.FIRST_WAKE_MS)
        }
    }

    override suspend fun setEveningPingEnabled(enabled: Boolean) {
        context.healthPrismDataStore.edit { it[Keys.EVENING_PING_ENABLED] = enabled }
    }

    override suspend fun setEveningPingMinutes(minutes: Int) {
        context.healthPrismDataStore.edit { it[Keys.EVENING_PING_MIN] = minutes }
    }

    override suspend fun markEveningPingSent(epochDay: Long) {
        context.healthPrismDataStore.edit { it[Keys.LAST_EVENING_PING_DAY] = epochDay }
    }

    override suspend fun setRefreshIntervalMinutes(minutes: Int) {
        context.healthPrismDataStore.edit { it[Keys.REFRESH_INTERVAL] = minutes }
    }

    override suspend fun setSensitivity(level: SensitivityLevel) {
        context.healthPrismDataStore.edit { it[Keys.SENSITIVITY] = level.name }
    }

    override suspend fun setInitialBackfillDone(done: Boolean) {
        context.healthPrismDataStore.edit { it[Keys.INITIAL_BACKFILL_DONE] = done }
    }

    override suspend fun setSourceOverride(packageName: String, bucket: SourceBucket?) {
        context.healthPrismDataStore.edit { p ->
            val current = p[Keys.SOURCE_OVERRIDES]
                ?.filterNot { it.startsWith("$packageName|") }
                ?.toMutableSet()
                ?: mutableSetOf()
            if (bucket != null) {
                current.add("$packageName|${bucket.name}")
            }
            p[Keys.SOURCE_OVERRIDES] = current
        }
    }
}
