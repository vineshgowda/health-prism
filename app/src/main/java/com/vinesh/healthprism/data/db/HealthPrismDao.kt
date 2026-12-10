package com.vinesh.healthprism.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface HealthPrismDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetrics(items: List<DailyMetricEntity>)

    @Query("DELETE FROM daily_metric_summaries WHERE epochDay BETWEEN :startEpochDay AND :endEpochDay")
    suspend fun deleteMetricsInRange(startEpochDay: Long, endEpochDay: Long)

    @Transaction
    suspend fun replaceMetricsInRange(
        startEpochDay: Long,
        endEpochDay: Long,
        items: List<DailyMetricEntity>
    ) {
        deleteMetricsInRange(startEpochDay, endEpochDay)
        if (items.isNotEmpty()) {
            upsertMetrics(items)
        }
    }

    @Query("SELECT * FROM daily_metric_summaries WHERE epochDay BETWEEN :startEpochDay AND :endEpochDay ORDER BY epochDay ASC")
    fun observeMetricsInRange(startEpochDay: Long, endEpochDay: Long): Flow<List<DailyMetricEntity>>

    @Query("SELECT * FROM daily_metric_summaries WHERE epochDay BETWEEN :startEpochDay AND :endEpochDay ORDER BY epochDay ASC")
    suspend fun getMetricsInRange(startEpochDay: Long, endEpochDay: Long): List<DailyMetricEntity>

    @Query(
        "SELECT * FROM daily_metric_summaries " +
            "WHERE metricType = :metricType AND source = :source " +
            "AND epochDay >= :startEpochDay AND epochDay < :endEpochDayExclusive " +
            "ORDER BY epochDay ASC"
    )
    suspend fun getMetricHistoryForBaseline(
        metricType: String,
        source: String,
        startEpochDay: Long,
        endEpochDayExclusive: Long
    ): List<DailyMetricEntity>

    @Query("DELETE FROM anomaly_events WHERE epochDay = :epochDay")
    suspend fun deleteAnomaliesForDay(epochDay: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnomalies(events: List<AnomalyEventEntity>)

    @Transaction
    suspend fun replaceAnomaliesForDay(epochDay: Long, events: List<AnomalyEventEntity>) {
        deleteAnomaliesForDay(epochDay)
        if (events.isNotEmpty()) {
            insertAnomalies(events)
        }
    }

    @Query("SELECT * FROM anomaly_events WHERE epochDay = :epochDay AND dismissed = 0 ORDER BY id ASC")
    fun observeAnomaliesForDay(epochDay: Long): Flow<List<AnomalyEventEntity>>

    @Query("SELECT * FROM anomaly_events WHERE epochDay = :epochDay AND dismissed = 0 ORDER BY id ASC")
    suspend fun getAnomaliesForDay(epochDay: Long): List<AnomalyEventEntity>

    @Query("SELECT * FROM anomaly_events WHERE epochDay BETWEEN :startEpochDay AND :endEpochDay AND dismissed = 0 ORDER BY epochDay DESC, id ASC")
    fun observeAnomaliesInRange(startEpochDay: Long, endEpochDay: Long): Flow<List<AnomalyEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncLog(log: SyncLogEntity)

    @Query("SELECT * FROM sync_history ORDER BY timestampMs DESC LIMIT 1")
    fun observeLatestSyncLog(): Flow<SyncLogEntity?>

    @Query("SELECT * FROM sync_history ORDER BY timestampMs DESC LIMIT 1")
    suspend fun getLatestSyncLog(): SyncLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDiscoveredSource(source: DiscoveredSourceEntity)

    @Query("SELECT * FROM discovered_sources ORDER BY lastSeenAtMs DESC")
    fun observeDiscoveredSources(): Flow<List<DiscoveredSourceEntity>>

    @Query("SELECT * FROM discovered_sources ORDER BY lastSeenAtMs DESC")
    suspend fun getDiscoveredSources(): List<DiscoveredSourceEntity>
}
