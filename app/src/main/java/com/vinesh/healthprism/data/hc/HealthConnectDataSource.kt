package com.vinesh.healthprism.data.hc

import com.vinesh.healthprism.domain.SleepSyncSignal
import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.SourceBucket
import java.time.LocalDate
import java.time.ZoneId

data class RawDaySyncBundle(
    val metrics: List<DailyMetric>,
    val overnightSleeps: List<SleepSyncSignal>,
    val discoveredPackages: Set<String>,
    val skippedRecordTypes: List<String>
)

interface HealthConnectDataSource {
    suspend fun isAvailable(): Boolean
    suspend fun getGrantedPermissions(): Set<String>
    suspend fun readRangeAggregated(
        startDate: LocalDate,
        endDate: LocalDate,
        overrides: Map<String, SourceBucket>,
        zoneId: ZoneId
    ): RawDaySyncBundle
}
