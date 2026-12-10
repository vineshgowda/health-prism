package com.vinesh.healthprism.data.hc

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SkinTemperatureRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.vinesh.healthprism.domain.AggregationEngine
import com.vinesh.healthprism.domain.SleepSyncSignal
import com.vinesh.healthprism.domain.SourceClassifier
import com.vinesh.healthprism.domain.model.DailyMetric
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SourceBucket
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.reflect.KClass

object HealthConnectSlicing {
    fun attributeOvernightVitalDay(
        sampleTime: Instant,
        source: SourceBucket,
        sleepWindows: Map<Pair<Long, SourceBucket>, Pair<Instant, Instant>>,
        zoneId: ZoneId
    ): Long {
        // Match against any overnight sleep window for this source (handles pre-midnight samples cleanly).
        for ((key, win) in sleepWindows) {
            if (key.second == source) {
                val padStart = win.first.minus(Duration.ofMinutes(30))
                val padEnd = win.second.plus(Duration.ofMinutes(30))
                if (!sampleTime.isBefore(padStart) && !sampleTime.isAfter(padEnd)) {
                    return key.first
                }
            }
        }
        return sampleTime.atZone(zoneId).toLocalDate().toEpochDay()
    }

    fun selectDaytimeHeartRate(
        samples: List<Pair<Instant, Double>>,
        sleepEnd: Instant?,
        zoneId: ZoneId
    ): List<Pair<Instant, Double>> = samples.filter { (time, _) ->
        if (sleepEnd != null) time.isAfter(sleepEnd)
        else time.atZone(zoneId).hour >= 7
    }
}

class HealthConnectReader(private val context: Context) : HealthConnectDataSource {

    private fun clientOrNull(): HealthConnectClient? = runCatching {
        if (HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(context)
        } else null
    }.getOrNull()

    override suspend fun isAvailable(): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    override suspend fun getGrantedPermissions(): Set<String> {
        val client = clientOrNull() ?: return emptySet()
        return runCatching { client.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())
    }

    override suspend fun readRangeAggregated(
        startDate: LocalDate,
        endDate: LocalDate,
        overrides: Map<String, SourceBucket>,
        zoneId: ZoneId
    ): RawDaySyncBundle {
        val client = clientOrNull() ?: return RawDaySyncBundle(emptyList(), emptyList(), emptySet(), emptyList())

        val startInstant = startDate.atStartOfDay(zoneId).toInstant()
        val endInstant = endDate.plusDays(1).atStartOfDay(zoneId).toInstant()
        // Query sleep starting 12h earlier so cross-midnight sessions ending on startDate are captured.
        val sleepStartInstant = startInstant.minus(Duration.ofHours(12))

        val startEpochDay = startDate.toEpochDay()
        val endEpochDay = endDate.toEpochDay()
        val discovered = mutableSetOf<String>()
        val skipped = mutableListOf<String>()
        val metrics = mutableListOf<DailyMetric>()
        val overnightSleeps = mutableListOf<SleepSyncSignal>()

        fun classify(pkg: String): SourceBucket {
            if (pkg.isNotBlank()) discovered.add(pkg)
            return SourceClassifier.classify(pkg, overrides)
        }

        // 1. Sleep Sessions (build overnight windows first so vitals can slice overnight vs daytime)
        val sleepWindowsByDayAndSource = mutableMapOf<Pair<Long, SourceBucket>, Pair<Instant, Instant>>()
        val sleepRecords = readAllSafe(client, SleepSessionRecord::class, sleepStartInstant, endInstant, skipped)
        if (sleepRecords.isNotEmpty()) {
            val grouped = sleepRecords
                .filter { rec ->
                    val attributedDay = AggregationEngine.attributeSleepDate(rec.endTime.atZone(zoneId)).toEpochDay()
                    attributedDay in startEpochDay..endEpochDay
                }
                .groupBy { rec ->
                    val day = AggregationEngine.attributeSleepDate(rec.endTime.atZone(zoneId)).toEpochDay()
                    day to classify(rec.metadata.dataOrigin.packageName)
                }

            for ((key, recs) in grouped) {
                val (day, src) = key
                var totalMins = 0.0
                var deepMins = 0L
                var remMins = 0L
                var lightMins = 0L
                var awakeMins = 0L

                var mainStart: Instant? = null
                var mainEnd: Instant? = null
                var longestOvernightMins = 0L

                for (r in recs) {
                    val dur = Duration.between(r.startTime, r.endTime).toMinutes().coerceAtLeast(0)
                    totalMins += dur
                    if (AggregationEngine.isOvernightSleep(r.startTime, r.endTime, zoneId) && dur > longestOvernightMins) {
                        longestOvernightMins = dur
                        mainStart = r.startTime
                        mainEnd = r.endTime
                    }
                    for (stage in r.stages) {
                        val sMins = Duration.between(stage.startTime, stage.endTime).toMinutes().coerceAtLeast(0)
                        when (stage.stage) {
                            SleepSessionRecord.STAGE_TYPE_DEEP -> deepMins += sMins
                            SleepSessionRecord.STAGE_TYPE_REM -> remMins += sMins
                            SleepSessionRecord.STAGE_TYPE_LIGHT -> lightMins += sMins
                            SleepSessionRecord.STAGE_TYPE_AWAKE,
                            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> awakeMins += sMins
                        }
                    }
                }

                if (mainStart != null && mainEnd != null) {
                    sleepWindowsByDayAndSource[day to src] = mainStart to mainEnd
                    if (day == endEpochDay) {
                        overnightSleeps.add(
                            SleepSyncSignal(
                                source = src,
                                endTimeMs = mainEnd.toEpochMilli(),
                                durationMinutes = longestOvernightMins
                            )
                        )
                    }
                }

                val meta = if (deepMins > 0 || remMins > 0 || lightMins > 0) {
                    """{"deep":$deepMins,"rem":$remMins,"light":$lightMins,"awake":$awakeMins}"""
                } else null

                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.SLEEP,
                        source = src,
                        primaryValue = totalMins,
                        secondaryValue = (deepMins + remMins).takeIf { it > 0 }?.toDouble(),
                        sampleCount = recs.size,
                        metadataJson = meta,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }
        }

        // Helper for overnight vitals (HRV, SpO2, RespRate)
        fun isInOvernightSlice(day: Long, src: SourceBucket, time: Instant): Boolean {
            val win = sleepWindowsByDayAndSource[day to src]
            if (win != null) {
                return !time.isBefore(win.first.minus(Duration.ofMinutes(30))) &&
                    !time.isAfter(win.second.plus(Duration.ofMinutes(30)))
            }
            val hour = time.atZone(zoneId).hour
            return hour in 0..10
        }

        // 2. Overnight HRV (query from sleepStartInstant so pre-midnight sleep HRV attributes to wake-up day)
        val hrvRecords = readAllSafe(client, HeartRateVariabilityRmssdRecord::class, sleepStartInstant, endInstant, skipped)
        hrvRecords
            .groupBy { rec ->
                val src = classify(rec.metadata.dataOrigin.packageName)
                val day = HealthConnectSlicing.attributeOvernightVitalDay(rec.time, src, sleepWindowsByDayAndSource, zoneId)
                day to src
            }
            .filterKeys { (day, _) -> day in startEpochDay..endEpochDay }
            .forEach { (key, recs) ->
                val (day, src) = key
                val overnight = recs.filter { isInOvernightSlice(day, src, it.time) }.ifEmpty { recs }
                val vals = overnight.map { it.heartRateVariabilityMillis }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.HRV,
                        source = src,
                        primaryValue = vals.average(),
                        minValue = vals.minOrNull(),
                        maxValue = vals.maxOrNull(),
                        sampleCount = vals.size,
                        sourceUpdatedAtMs = overnight.maxOf { it.time.toEpochMilli() }
                    )
                )
            }

        // 3. Resting HR
        val rhrRecords = readAllSafe(client, RestingHeartRateRecord::class, startInstant, endInstant, skipped)
        rhrRecords
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val vals = recs.map { it.beatsPerMinute.toDouble() }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.RESTING_HR,
                        source = src,
                        primaryValue = vals.average(),
                        minValue = vals.minOrNull(),
                        maxValue = vals.maxOrNull(),
                        sampleCount = vals.size,
                        sourceUpdatedAtMs = recs.maxOf { it.time.toEpochMilli() }
                    )
                )
            }

        // 4. Overnight SpO2 (query from sleepStartInstant so pre-midnight sleep SpO2 attributes to wake-up day)
        val spo2Records = readAllSafe(client, OxygenSaturationRecord::class, sleepStartInstant, endInstant, skipped)
        spo2Records
            .groupBy { rec ->
                val src = classify(rec.metadata.dataOrigin.packageName)
                val day = HealthConnectSlicing.attributeOvernightVitalDay(rec.time, src, sleepWindowsByDayAndSource, zoneId)
                day to src
            }
            .filterKeys { (day, _) -> day in startEpochDay..endEpochDay }
            .forEach { (key, recs) ->
                val (day, src) = key
                val overnight = recs.filter { isInOvernightSlice(day, src, it.time) }.ifEmpty { recs }
                val vals = overnight.map { it.percentage.value }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.SPO2,
                        source = src,
                        primaryValue = vals.average(),
                        minValue = vals.minOrNull(),
                        maxValue = vals.maxOrNull(),
                        sampleCount = vals.size,
                        sourceUpdatedAtMs = overnight.maxOf { it.time.toEpochMilli() }
                    )
                )
            }

        // 5. Skin Temperature Delta
        val skinRecords = readAllSafe(client, SkinTemperatureRecord::class, sleepStartInstant, endInstant, skipped)
        skinRecords
            .filter { it.endTime.atZone(zoneId).toLocalDate().toEpochDay() in startEpochDay..endEpochDay }
            .groupBy { it.endTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val deltas = recs.flatMap { r -> r.deltas.map { it.delta.inCelsius } }
                if (deltas.isNotEmpty()) {
                    metrics.add(
                        DailyMetric(
                            epochDay = day,
                            metricType = MetricType.SKIN_TEMP,
                            source = src,
                            primaryValue = deltas.average(),
                            minValue = deltas.minOrNull(),
                            maxValue = deltas.maxOrNull(),
                            sampleCount = deltas.size,
                            sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                        )
                    )
                }
            }

        // 6. Respiratory Rate (query from sleepStartInstant so pre-midnight sleep samples attribute to wake-up day)
        val respRecords = readAllSafe(client, RespiratoryRateRecord::class, sleepStartInstant, endInstant, skipped)
        respRecords
            .groupBy { rec ->
                val src = classify(rec.metadata.dataOrigin.packageName)
                val day = HealthConnectSlicing.attributeOvernightVitalDay(rec.time, src, sleepWindowsByDayAndSource, zoneId)
                day to src
            }
            .filterKeys { (day, _) -> day in startEpochDay..endEpochDay }
            .forEach { (key, recs) ->
                val (day, src) = key
                val overnight = recs.filter { isInOvernightSlice(day, src, it.time) }.ifEmpty { recs }
                val vals = overnight.map { it.rate }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.RESPIRATORY_RATE,
                        source = src,
                        primaryValue = vals.average(),
                        minValue = vals.minOrNull(),
                        maxValue = vals.maxOrNull(),
                        sampleCount = vals.size,
                        sourceUpdatedAtMs = overnight.maxOf { it.time.toEpochMilli() }
                    )
                )
            }

        // 7. Steps (sum per day per source)
        val stepsRecords = readAllSafe(client, StepsRecord::class, startInstant, endInstant, skipped)
        stepsRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.STEPS,
                        source = src,
                        primaryValue = recs.sumOf { it.count }.toDouble(),
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }

        // 8. Calories Burned (prefer ActiveCaloriesBurnedRecord, fallback to TotalCaloriesBurnedRecord
        // since Samsung Health and Fitbit write TotalCaloriesBurnedRecord to Health Connect)
        val activeCalRecords = readAllSafe(client, ActiveCaloriesBurnedRecord::class, startInstant, endInstant, skipped)
        val activeCalKeys = mutableSetOf<Pair<Long, SourceBucket>>()
        activeCalRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                activeCalKeys.add(key)
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.ACTIVE_CALORIES,
                        source = src,
                        primaryValue = recs.sumOf { it.energy.inKilocalories },
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }

        val totalCalRecords = readAllSafe(client, TotalCaloriesBurnedRecord::class, startInstant, endInstant, skipped)
        totalCalRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                if (key in activeCalKeys) return@forEach
                val (day, src) = key
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.ACTIVE_CALORIES,
                        source = src,
                        primaryValue = recs.sumOf { it.energy.inKilocalories },
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }

        // 9. Workouts / Exercise Sessions
        val exRecords = readAllSafe(client, ExerciseSessionRecord::class, startInstant, endInstant, skipped)
        exRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val totalMins = recs.sumOf { Duration.between(it.startTime, it.endTime).toMinutes().coerceAtLeast(0) }.toDouble()
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.WORKOUTS,
                        source = src,
                        primaryValue = totalMins,
                        secondaryValue = recs.size.toDouble(),
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }

        // 10. Daytime Heart Rate
        val hrRecords = readAllSafe(client, HeartRateRecord::class, startInstant, endInstant, skipped)
        if (hrRecords.isNotEmpty()) {
            data class HrPoint(val day: Long, val src: SourceBucket, val time: Instant, val bpm: Double)
            val points = hrRecords.flatMap { rec ->
                val src = classify(rec.metadata.dataOrigin.packageName)
                rec.samples.map { s ->
                    HrPoint(s.time.atZone(zoneId).toLocalDate().toEpochDay(), src, s.time, s.beatsPerMinute.toDouble())
                }
            }
            points
                .groupBy { it.day to it.src }
                .forEach { (key, pts) ->
                    val (day, src) = key
                    val sleepEnd = sleepWindowsByDayAndSource[day to src]?.second
                    val daytime = HealthConnectSlicing.selectDaytimeHeartRate(
                        samples = pts.map { it.time to it.bpm },
                        sleepEnd = sleepEnd,
                        zoneId = zoneId
                    )
                    if (daytime.isNotEmpty()) {
                        val vals = daytime.map { it.second }
                        metrics.add(
                            DailyMetric(
                                epochDay = day,
                                metricType = MetricType.DAYTIME_HR,
                                source = src,
                                primaryValue = vals.average(),
                                minValue = vals.minOrNull(),
                                maxValue = vals.maxOrNull(),
                                sampleCount = vals.size,
                                sourceUpdatedAtMs = daytime.maxOf { it.first.toEpochMilli() }
                            )
                        )
                    }
                }
        }

        // 11. Weight & Body Fat (combined per day/source)
        val weightRecords = readAllSafe(client, WeightRecord::class, startInstant, endInstant, skipped)
        val fatRecords = readAllSafe(client, BodyFatRecord::class, startInstant, endInstant, skipped)
        val fatByKey = fatRecords
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .mapValues { (_, list) -> list.maxBy { it.time }.percentage.value }
        weightRecords
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val latest = recs.maxBy { it.time }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.WEIGHT_BODY_FAT,
                        source = src,
                        primaryValue = latest.weight.inKilograms,
                        secondaryValue = fatByKey[key],
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = latest.time.toEpochMilli()
                    )
                )
            }

        // 12. Blood Pressure
        val bpRecords = readAllSafe(client, BloodPressureRecord::class, startInstant, endInstant, skipped)
        bpRecords
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val sysVals = recs.map { it.systolic.inMillimetersOfMercury }
                val diaVals = recs.map { it.diastolic.inMillimetersOfMercury }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.BLOOD_PRESSURE,
                        source = src,
                        primaryValue = sysVals.average(),
                        secondaryValue = diaVals.average(),
                        minValue = sysVals.minOrNull(),
                        maxValue = sysVals.maxOrNull(),
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.time.toEpochMilli() }
                    )
                )
            }

        // 13. Distance (km)
        val distRecords = readAllSafe(client, DistanceRecord::class, startInstant, endInstant, skipped)
        distRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.DISTANCE,
                        source = src,
                        primaryValue = recs.sumOf { it.distance.inKilometers },
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }

        // 14. VO2 Max
        val vo2Records = readAllSafe(client, Vo2MaxRecord::class, startInstant, endInstant, skipped)
        vo2Records
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val latest = recs.maxBy { it.time }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.VO2_MAX,
                        source = src,
                        primaryValue = latest.vo2MillilitersPerMinuteKilogram,
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = latest.time.toEpochMilli()
                    )
                )
            }

        // 15. Basal Metabolic Rate (kcal/day)
        val bmrRecords = readAllSafe(client, BasalMetabolicRateRecord::class, startInstant, endInstant, skipped)
        bmrRecords
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val latest = recs.maxBy { it.time }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.BASAL_METABOLIC_RATE,
                        source = src,
                        primaryValue = latest.basalMetabolicRate.inKilocaloriesPerDay,
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = latest.time.toEpochMilli()
                    )
                )
            }

        // 16. Floors Climbed
        val floorRecords = readAllSafe(client, FloorsClimbedRecord::class, startInstant, endInstant, skipped)
        floorRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.FLOORS_CLIMBED,
                        source = src,
                        primaryValue = recs.sumOf { it.floors },
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }

        // 17. Hydration (liters)
        val hydrationRecords = readAllSafe(client, HydrationRecord::class, startInstant, endInstant, skipped)
        hydrationRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.HYDRATION,
                        source = src,
                        primaryValue = recs.sumOf { it.volume.inLiters },
                        sampleCount = recs.size,
                        sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                    )
                )
            }

        // 18. Nutrition (kcal intake)
        val nutritionRecords = readAllSafe(client, NutritionRecord::class, startInstant, endInstant, skipped)
        nutritionRecords
            .groupBy { it.startTime.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val totalKcal = recs.sumOf { it.energy?.inKilocalories ?: 0.0 }
                if (totalKcal > 0.0) {
                    metrics.add(
                        DailyMetric(
                            epochDay = day,
                            metricType = MetricType.NUTRITION,
                            source = src,
                            primaryValue = totalKcal,
                            sampleCount = recs.size,
                            sourceUpdatedAtMs = recs.maxOf { it.endTime.toEpochMilli() }
                        )
                    )
                }
            }

        // 19. Blood Glucose (mg/dL)
        val glucoseRecords = readAllSafe(client, BloodGlucoseRecord::class, startInstant, endInstant, skipped)
        glucoseRecords
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val vals = recs.map { it.level.inMilligramsPerDeciliter }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.BLOOD_GLUCOSE,
                        source = src,
                        primaryValue = vals.average(),
                        minValue = vals.minOrNull(),
                        maxValue = vals.maxOrNull(),
                        sampleCount = vals.size,
                        sourceUpdatedAtMs = recs.maxOf { it.time.toEpochMilli() }
                    )
                )
            }

        // 20. Body Temperature (°C)
        val bodyTempRecords = readAllSafe(client, BodyTemperatureRecord::class, startInstant, endInstant, skipped)
        bodyTempRecords
            .groupBy { it.time.atZone(zoneId).toLocalDate().toEpochDay() to classify(it.metadata.dataOrigin.packageName) }
            .forEach { (key, recs) ->
                val (day, src) = key
                val vals = recs.map { it.temperature.inCelsius }
                metrics.add(
                    DailyMetric(
                        epochDay = day,
                        metricType = MetricType.BODY_TEMPERATURE,
                        source = src,
                        primaryValue = vals.average(),
                        minValue = vals.minOrNull(),
                        maxValue = vals.maxOrNull(),
                        sampleCount = vals.size,
                        sourceUpdatedAtMs = recs.maxOf { it.time.toEpochMilli() }
                    )
                )
            }

        return RawDaySyncBundle(
            metrics = metrics.filter { it.epochDay in startEpochDay..endEpochDay },
            overnightSleeps = overnightSleeps,
            discoveredPackages = discovered,
            skippedRecordTypes = skipped
        )
    }

    private suspend fun <T : Record> readAllSafe(
        client: HealthConnectClient,
        recordType: KClass<T>,
        start: Instant,
        end: Instant,
        skipped: MutableList<String>
    ): List<T> {
        val result = mutableListOf<T>()
        var pageToken: String? = null
        return try {
            do {
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = recordType,
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                        pageToken = pageToken
                    )
                )
                result.addAll(response.records)
                pageToken = response.pageToken
            } while (pageToken != null)
            result
        } catch (_: SecurityException) {
            skipped.add(recordType.simpleName ?: "Unknown")
            emptyList()
        } catch (_: Exception) {
            skipped.add(recordType.simpleName ?: "Unknown")
            emptyList()
        }
    }
}
