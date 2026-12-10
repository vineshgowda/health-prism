# HealthPrism Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build **HealthPrism**, a modern single-screen Android health dashboard + full-page hourly widget that reads Samsung Health and Google Health / Fitbit data from Health Connect, persists Day/Week/Month history locally, highlights abnormalities, delivers context-aware Morning wake-up and Evening pings, and pushes cleanly to a new public GitHub repo `vineshgowda/health-prism`.

**Architecture:** Single-module Kotlin Android app (`com.vinesh.healthprism`) layered into Health Connect ingestion (`data/hc`), Room SQLite persistence (`data/db`) + DataStore preferences (`data/prefs`), pure-Kotlin unit-tested domain engines (`domain`: `AggregationEngine`, `AnomalyDetector`, `WakeUpEvaluator`, `SyncCoordinator`), background schedulers/notifications (`worker`: `WorkManager` hourly sync + Doze-safe `AlarmManager` morning probes & evening alarm), Material 3 Jetpack Compose UI (`ui`), and a full-page Jetpack Glance widget (`widget`).

**Tech Stack:** Kotlin 2.1.20, AGP 8.9.1, Gradle 8.11.1, Jetpack Compose (Material 3), Jetpack Glance 1.2.0, AndroidX Health Connect `1.1.0`, Room `2.7.1` (KSP), DataStore Preferences `1.1.4`, WorkManager `2.10.0`, JUnit 4 + Kotlin Coroutines Test.

**Spec:** `docs/superpowers/specs/2026-12-10-health-prism-design.md`

## Global Constraints

- **Platform:** Android 14+ (`minSdk = 34`, `compileSdk = 36`, `targetSdk = 35`), Java 17 bytecode target, built with Gradle 8.11.1.
- **Single App / No Dual Apps:** Exactly ONE `applicationId` (`com.vinesh.healthprism`) and ONE `android.intent.category.LAUNCHER` activity (`MainActivity`); never install or declare secondary launcher icons/apps.
- **Custom Adaptive App Icon:** Polished vector adaptive icon (`ic_launcher` + `ic_launcher_round`) representing dual-source health prism + pulse wave, plus monochrome notification icon `ic_stat_health_prism`.
- **Pure Health Connect (Read-Only):** Zero proprietary vendor SDK `.aar`s, zero OCR, zero Health Connect writes, zero cloud backends.
- **Strict Morning vs. Evening Metric Split:**
  - `MORNING` (6 metrics): `SLEEP`, `HRV`, `RESTING_HR`, `SPO2`, `SKIN_TEMP`, `RESPIRATORY_RATE`.
  - `EVENING` (6 metrics): `STEPS`, `ACTIVE_CALORIES`, `WORKOUTS`, `DAYTIME_HR`, `WEIGHT_BODY_FAT`, `BLOOD_PRESSURE`.
- **Zero Persistent Background Notifications:** Morning wake-up detection uses `AlarmManager.setAndAllowWhileIdle` 20-min probes inside `[windowStart, windowEnd]`—never a foreground service.
- **Clean 2-Source Display:** Dashboard, Widget, Pings, and `AnomalyDetector` operate strictly on `SAMSUNG` vs `GOOGLE`; unmapped Health Connect packages are recorded for 1-tap reassignment in Settings (`OTHER`).
- **Repository:** Independent git repo at `c:\Users\vines\Projects\SamsungGoogleHealthDashboard\health-prism`, published as public GitHub repo `vineshgowda/health-prism`.

## Review Focus

1. **Cross-midnight sleep attribution & daytime nap exclusion:** Sleep from `23:30` day `D-1` to `06:50` day `D` must be stored on day `D`; a 45-min afternoon nap (`14:00–14:45`) must NOT trigger a morning wake-up ping (requires `duration >= 3h` ending in `[03:00, now]`) while still counting toward daily sleep minutes. *(Pinned in Task 3 `AggregationEngineTest` & `WakeUpEvaluatorTest`)*
2. **Zero-variance 30-day baseline (`σ == 0`):** Identical 30-day values (e.g. `SpO2 = 97%` every day) must never divide by zero, emit `NaN`, or false-alarm on sub-floor noise; only practical-floor or clinical breaches may fire. *(Pinned in Task 3 `AnomalyDetectorTest`)*
3. **Partial-source sync (one watch missing):** When only `SAMSUNG` or only `GOOGLE` has data for a period, rollups, delta calculations, widget rows, and ping lines must render the available side and `—` for the missing side without crashing or emitting a disagreement chip. *(Pinned in Task 3 `AggregationEngineTest` & Task 5 `PingNotificationBuilderTest`)*
4. **Strict Morning/Evening ping isolation & once-per-day guard:** Morning ping must NEVER contain evening metrics (`Steps`, `Active Calories`, `Workouts`, `Daytime HR`, `Weight`, `BP`); Evening ping must NEVER contain morning metrics (`Sleep`, `HRV`, `RHR`, `SpO2`, `Skin Temp`, `Resp Rate`); neither may fire twice on the same `epochDay`. *(Pinned in Task 3 `WakeUpEvaluatorTest` & Task 5 `PingNotificationBuilderTest`)*
5. **Partial/revoked Health Connect permissions:** If some record permissions or `READ_HEALTH_DATA_HISTORY` are denied, `HealthConnectReader` must catch `SecurityException` per record type, keep syncing granted metrics, gracefully degrade backfill from 180 days to 30 days, and never crash background workers. *(Pinned in Task 4 `SyncCoordinatorTest`)*

---

## File Map

```text
health-prism/
├── build.gradle.kts, settings.gradle.kts, gradle.properties, .gitignore, README.md
├── gradle/libs.versions.toml, gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/
        │   │   ├── drawable/ic_launcher_background.xml, ic_launcher_foreground.xml, ic_stat_health_prism.xml
        │   │   ├── mipmap-anydpi-v26/ic_launcher.xml, ic_launcher_round.xml
        │   │   ├── values/strings.xml, themes.xml
        │   │   └── xml/health_prism_widget_info.xml
        │   └── java/com/vinesh/healthprism/
        │       ├── HealthPrismApp.kt
        │       ├── MainActivity.kt
        │       ├── PermissionsRationaleActivity.kt
        │       ├── domain/model/HealthModels.kt
        │       ├── domain/SourceClassifier.kt
        │       ├── domain/AggregationEngine.kt
        │       ├── domain/AnomalyDetector.kt
        │       ├── domain/WakeUpEvaluator.kt
        │       ├── domain/SyncCoordinator.kt
        │       ├── data/db/Entities.kt, HealthPrismDao.kt, HealthPrismDatabase.kt
        │       ├── data/prefs/PreferencesRepository.kt
        │       ├── data/hc/HealthConnectPermissions.kt, HealthConnectDataSource.kt, HealthConnectReader.kt
        │       ├── worker/PingNotificationBuilder.kt, ScheduleManager.kt, HourlySyncWorker.kt,
        │       │          HistoryBackfillWorker.kt, MorningWakeProbeReceiver.kt, EveningPingReceiver.kt,
        │       │          BootRescheduleReceiver.kt
        │       ├── ui/theme/Theme.kt
        │       ├── ui/DashboardViewModel.kt, DashboardScreen.kt, SettingsScreen.kt,
        │       │      Components.kt, SparklineChart.kt
        │       └── widget/HealthPrismWidget.kt, HealthPrismWidgetReceiver.kt
        └── test/java/com/vinesh/healthprism/
            ├── domain/HealthModelsTest.kt, SourceClassifierTest.kt, AggregationEngineTest.kt,
            │          AnomalyDetectorTest.kt, WakeUpEvaluatorTest.kt, SyncCoordinatorTest.kt
            └── worker/PingNotificationBuilderTest.kt, ScheduleManagerTest.kt
```

---

### Task 1: Project Scaffold, Adaptive App Icon, Manifest & Core Domain Models

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `.gitignore`
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/drawable/ic_launcher_background.xml`, `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/drawable/ic_stat_health_prism.xml`, `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values/themes.xml`, `app/src/main/res/xml/health_prism_widget_info.xml`
- Create: `app/src/main/java/com/vinesh/healthprism/domain/model/HealthModels.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/domain/HealthModelsTest.kt`

**Interfaces:**
- Consumes: None
- Produces:
  - `enum class MetricContext { MORNING, EVENING }`
  - `enum class SourceBucket { SAMSUNG, GOOGLE, OTHER }`
  - `enum class TimeRange { DAY, WEEK, MONTH }`
  - `enum class AnomalySeverity { WARNING, CRITICAL }`
  - `enum class AnomalyReasonType { CLINICAL, BASELINE_DRIFT }`
  - `enum class SensitivityLevel(val sigmaMultiplier: Double)` (`RELAXED(2.5)`, `STANDARD(2.0)`, `SENSITIVE(1.5)`)
  - `enum class MetricType(val displayName: String, val unit: String, val context: MetricContext, val isAdditive: Boolean, val defaultOnWidget: Boolean)` — all 12 metrics from spec Section 5.1
  - `data class DailyMetric(val epochDay: Long, val metricType: MetricType, val source: SourceBucket, val primaryValue: Double, val secondaryValue: Double? = null, val minValue: Double? = null, val maxValue: Double? = null, val sampleCount: Int = 1, val metadataJson: String? = null, val sourceUpdatedAtMs: Long = 0L)`
  - `data class SourceValueSummary(val primary: Double, val secondary: Double? = null, val total: Double? = null, val min: Double? = null, val max: Double? = null, val daysTracked: Int = 1, val metadataJson: String? = null)`
  - `data class SparklinePoint(val epochDay: Long, val samsungValue: Double?, val googleValue: Double?)`
  - `data class MetricComparisonCard(val metricType: MetricType, val samsung: SourceValueSummary?, val google: SourceValueSummary?, val deltaLabel: String?, val hasSourceDisagreement: Boolean, val anomalies: List<AnomalyAlert>, val sparkline: List<SparklinePoint>)`
  - `data class AnomalyAlert(val epochDay: Long, val metricType: MetricType, val source: SourceBucket, val severity: AnomalySeverity, val reasonType: AnomalyReasonType, val title: String, val detail: String, val observedValue: Double, val baselineMean: Double?)`

- [ ] **Step 1: Initialize standalone git repo and Gradle project scaffold**
  Initialize git inside `c:\Users\vines\Projects\SamsungGoogleHealthDashboard\health-prism`, create `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, Gradle 8.11.1 wrapper (`gradlew`, `gradlew.bat`, `gradle-wrapper.properties`, `gradle-wrapper.jar` bootstrapped from cached gradle 8.11.1), `.gitignore`, and `app/build.gradle.kts` (`applicationId = "com.vinesh.healthprism"`, `minSdk = 34`, `compileSdk = 36`, `targetSdk = 35`, Compose + KSP + Room + Glance + Health Connect `1.1.0` + DataStore + WorkManager + JUnit4 + Coroutines Test).

- [ ] **Step 2: Create custom adaptive vector app icon, resources, and single-launcher `AndroidManifest.xml`**
  - `ic_launcher_background.xml`: deep navy-to-slate radial gradient (`#0F172A` → `#1E1B4B`) with subtle prism facet geometry.
  - `ic_launcher_foreground.xml`: crisp translucent prism diamond enclosing interlocking Samsung-sapphire (`#38BDF8`) and Google-emerald (`#34D399`) ECG/pulse waveforms.
  - `ic_stat_health_prism.xml`: crisp white monochrome 24dp prism-pulse icon for notifications.
  - `AndroidManifest.xml`: declares strictly **one** `LAUNCHER` activity (`MainActivity`), `PermissionsRationaleActivity` with `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE` and Android 14+ `android.intent.action.VIEW_PERMISSION_USAGE` (`HEALTH_PERMISSIONS` category), all 12 Health Connect `READ_*` permissions + `READ_HEALTH_DATA_IN_BACKGROUND` + `READ_HEALTH_DATA_HISTORY`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, and `<queries><package android:name="com.google.android.apps.healthdata"/></queries>`.

- [ ] **Step 3: Write failing test `HealthModelsTest.kt`**
  Assert:
  - `MetricType.entries.size == 12`
  - `MetricType.morningMetrics()` equals exact set `{SLEEP, HRV, RESTING_HR, SPO2, SKIN_TEMP, RESPIRATORY_RATE}`
  - `MetricType.eveningMetrics()` equals exact set `{STEPS, ACTIVE_CALORIES, WORKOUTS, DAYTIME_HR, WEIGHT_BODY_FAT, BLOOD_PRESSURE}`
  - `morningMetrics().intersect(eveningMetrics())` is empty
  - `MetricType.defaultWidgetMetrics().size == 8`
  - `SensitivityLevel.STANDARD.sigmaMultiplier == 2.0`, `SENSITIVE` == `1.5`, `RELAXED` == `2.5`

- [ ] **Step 4: Run test to verify failure**
  Run: `.\gradlew.bat testDebugUnitTest`
  Expected: FAIL (`Unresolved reference: MetricType`)

- [ ] **Step 5: Implement `HealthModels.kt` and minimal placeholder `HealthPrismApp`/`MainActivity`/`PermissionsRationaleActivity` so resources & manifest compile**
  Implement exact enums, data classes, and `MetricType.morningMetrics()` / `eveningMetrics()` / `defaultWidgetMetrics()` / `formatValue(...)` helpers in `app/src/main/java/com/vinesh/healthprism/domain/model/HealthModels.kt`.

- [ ] **Step 6: Run tests to verify pass**
  Run: `.\gradlew.bat testDebugUnitTest`
  Expected: PASS (`HealthModelsTest` all green)

- [ ] **Step 7: Commit**
  `git add -A && git commit -m "chore: scaffold HealthPrism Android app, adaptive icon, manifest, and domain models"`

---

### Task 2: Persistence Layer — Room Database, DataStore Preferences & `SourceClassifier`

**Files:**
- Create: `app/src/main/java/com/vinesh/healthprism/domain/SourceClassifier.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/data/db/Entities.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/data/db/HealthPrismDao.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/data/db/HealthPrismDatabase.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/data/prefs/PreferencesRepository.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/domain/SourceClassifierTest.kt`

**Interfaces:**
- Consumes: Task 1 `HealthModels.kt`
- Produces:
  - `object SourceClassifier`: `fun classify(packageName: String, customOverrides: Map<String, SourceBucket> = emptyMap()): SourceBucket`
  - Room entities: `DailyMetricEntity`, `AnomalyEventEntity`, `SyncLogEntity`, `DiscoveredSourceEntity`
  - `interface HealthPrismDao`:
    - `suspend fun upsertMetrics(items: List<DailyMetricEntity>)`
    - `fun observeMetricsInRange(startEpochDay: Long, endEpochDay: Long): Flow<List<DailyMetricEntity>>`
    - `suspend fun getMetricsInRange(startEpochDay: Long, endEpochDay: Long): List<DailyMetricEntity>`
    - `suspend fun getMetricHistoryForBaseline(metricType: String, source: String, startEpochDay: Long, endEpochDayExclusive: Long): List<DailyMetricEntity>`
    - `suspend fun replaceAnomaliesForDay(epochDay: Long, events: List<AnomalyEventEntity>)`
    - `fun observeAnomaliesForDay(epochDay: Long): Flow<List<AnomalyEventEntity>>`
    - `suspend fun getAnomaliesForDay(epochDay: Long): List<AnomalyEventEntity>`
    - `suspend fun insertSyncLog(log: SyncLogEntity)`
    - `fun observeLatestSyncLog(): Flow<SyncLogEntity?>`
    - `suspend fun upsertDiscoveredSource(source: DiscoveredSourceEntity)`
    - `fun observeDiscoveredSources(): Flow<List<DiscoveredSourceEntity>>`
  - `data class UserPreferences(...)` and `class PreferencesRepository(context: Context)`: `val preferencesFlow: Flow<UserPreferences>`, suspend mutators for dashboard/widget metric toggles, morning/evening ping settings, refresh interval, sensitivity, last ping dates, `firstWakeDetectedAtMs`, and custom source package overrides.

- [ ] **Step 1: Write failing test `SourceClassifierTest.kt`**
  Assert:
  - `"com.sec.android.app.shealth"` → `SourceBucket.SAMSUNG`
  - `"com.fitbit.FitbitMobile"`, `"com.google.android.apps.fitness"`, `"com.google.android.apps.healthdata"` → `SourceBucket.GOOGLE`
  - `"com.withings.wiscale2"` → `SourceBucket.OTHER`
  - Custom override `mapOf("com.withings.wiscale2" to SourceBucket.GOOGLE)` → `SourceBucket.GOOGLE`
  - Case-insensitive package matching and blank package → `SourceBucket.OTHER`

- [ ] **Step 2: Run test to verify failure**
  Run: `.\gradlew.bat testDebugUnitTest --tests "*.SourceClassifierTest"`
  Expected: FAIL

- [ ] **Step 3: Implement `SourceClassifier.kt`, Room `Entities.kt` / `HealthPrismDao.kt` / `HealthPrismDatabase.kt`, and `PreferencesRepository.kt`**
  - `DailyMetricEntity` primary key: `["epochDay", "metricType", "source"]`.
  - `UserPreferences` defaults match spec exactly: all 12 metrics enabled on dashboard, 8 default widget metrics, morning ping enabled (`05:00`–`11:30`, `syncWaitMinutes = 20`, `fallbackTime = 09:30`), evening ping enabled (`22:00`), `refreshIntervalMinutes = 60`, `sensitivity = STANDARD`.

- [ ] **Step 4: Run unit tests & Room KSP compilation**
  Run: `.\gradlew.bat testDebugUnitTest`
  Expected: PASS (Room DAO generated cleanly via KSP + `SourceClassifierTest` green)

- [ ] **Step 5: Commit**
  `git add -A && git commit -m "feat: add Room persistence, DataStore preferences, and source classifier"`

---

### Task 3: Pure Domain Engines — `AggregationEngine`, `AnomalyDetector` & `WakeUpEvaluator` (TDD)

**Files:**
- Create: `app/src/main/java/com/vinesh/healthprism/domain/AggregationEngine.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/domain/AnomalyDetector.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/domain/WakeUpEvaluator.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/domain/AggregationEngineTest.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/domain/AnomalyDetectorTest.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/domain/WakeUpEvaluatorTest.kt`

**Interfaces:**
- Consumes: Task 1 `HealthModels.kt`
- Produces:
  - `object AggregationEngine`:
    - `fun dateRangeFor(anchorDate: LocalDate, range: TimeRange): Pair<LocalDate, LocalDate>` (Day: `[D, D]`; Week: `[D-6, D]`; Month: `[firstOfMonth, lastOfMonth]`)
    - `fun buildComparisons(metrics: List<DailyMetric>, enabledMetrics: Set<MetricType>, rangeStart: LocalDate, rangeEnd: LocalDate, range: TimeRange, anomalies: List<AnomalyAlert> = emptyList()): List<MetricComparisonCard>`
    - `fun attributeSleepDate(sleepEnd: ZonedDateTime): LocalDate`
    - `fun isOvernightSleep(start: Instant, end: Instant, zoneId: ZoneId): Boolean` (`duration >= 180 min` and excludes afternoon naps `< 90 min` ending `11:30–22:00`)
  - `object AnomalyDetector`:
    - `fun detectForDay(epochDay: Long, todayMetrics: List<DailyMetric>, historyProvider: (MetricType, SourceBucket) -> List<Double>, sensitivity: SensitivityLevel): List<AnomalyAlert>`
  - `data class SleepSyncSignal(val source: SourceBucket, val endTimeMs: Long, val durationMinutes: Long)`
  - `enum class WakeDecisionType { FIRE_NOW, WAIT_FOR_SECOND_SOURCE, SKIP_ALREADY_SENT, SKIP_OUTSIDE_WINDOW, WAIT_NO_SLEEP_YET, SKIP_NO_OVERNIGHT_DATA }`
  - `data class WakeDecision(val type: WakeDecisionType, val firstWakeDetectedAtMs: Long? = null, val reason: String)`
  - `object WakeUpEvaluator`:
    - `fun evaluate(now: ZonedDateTime, lastMorningPingEpochDay: Long?, windowStartMinutes: Int, windowEndMinutes: Int, syncWaitMinutes: Int, fallbackMinutes: Int, firstWakeDetectedAtMs: Long?, todayOvernightSleeps: List<SleepSyncSignal>, hasAnyOvernightVitals: Boolean): WakeDecision`

- [ ] **Step 1: Write failing tests `AggregationEngineTest.kt`, `AnomalyDetectorTest.kt`, `WakeUpEvaluatorTest.kt`**
  Pin all spec rules + Review Focus cases:
  - `AggregationEngineTest`:
    - Cross-midnight sleep (`23:30 Dec 9 → 06:50 Dec 10`) attributes to `Dec 10`; 45-min afternoon nap (`14:00–14:45`) is NOT classified as overnight sleep.
    - Week (7d) & Month (calendar month) additive metrics compute both `primary` (daily average) and `total` (sum); vitals compute `primary` (average), `min`, `max`, and sparkline points per day.
    - Partial-source sync (Samsung present, Google missing) yields `samsung != null`, `google == null`, `deltaLabel == null`, `hasSourceDisagreement == false`.
    - Disagreement flags fire when Samsung vs Google diverge by >15% Steps, >45 min Sleep, >8 bpm RHR, or >15 ms HRV; `OTHER` bucket rows are ignored in 2-column cards.
  - `AnomalyDetectorTest`:
    - Clinical thresholds: SpO₂ `< 94%` (`WARNING`), `< 90%` (`CRITICAL`); RHR `> 90` / `< 45` (`WARNING`), `> 100` / `< 40` (`CRITICAL`); Skin Temp `>= +0.8°C` / `>= +1.2°C`; BP `>= 135/85` / `>= 145/95`; Sleep `< 5h`.
    - Zero-variance 30-day baseline (`σ == 0`, 30 days of `97%` SpO₂): `96.5%` does NOT crash or false-alarm; `94.5%` (>= 2% drop floor) flags `WARNING`.
    - Directional rules: High HRV (`+35%` above baseline) and long weekend sleep (`9.5h` vs `7.2h` avg) do NOT flag warnings; Low HRV (`-25%` & `> 2σ`) and Short Sleep (`-100m` & `> 2σ`) DO flag warnings.
    - Cumulative activity metrics (`STEPS`, `ACTIVE_CALORIES`, `WORKOUTS`) and `SourceBucket.OTHER` NEVER produce anomalies.
    - Sensitivity levels (`SENSITIVE 1.5σ` vs `RELAXED 2.5σ`) change flagging as expected; `< 7` history days skips baseline drift without crashing.
  - `WakeUpEvaluatorTest`:
    - Already sent today → `SKIP_ALREADY_SENT`
    - Outside `[05:00, 11:30]` → `SKIP_OUTSIDE_WINDOW`
    - Both Samsung & Google synced sleep `>= 3h` ending today → `FIRE_NOW` immediately
    - Only Samsung synced sleep ending 5 min ago → `WAIT_FOR_SECOND_SOURCE` with `firstWakeDetectedAtMs` recorded
    - Only Samsung synced sleep and 21 min elapsed since `max(T_end, firstWakeDetectedAtMs)` → `FIRE_NOW`
    - Short 45-min nap ignored as overnight sleep → `WAIT_NO_SLEEP_YET`
    - Past `fallbackTime` (`09:30`) with no sleep but overnight HRV present → `FIRE_NOW`; past `fallbackTime` with zero overnight vitals → `SKIP_NO_OVERNIGHT_DATA`

- [ ] **Step 2: Run tests to verify failure**
  Run: `.\gradlew.bat testDebugUnitTest --tests "*.AggregationEngineTest" --tests "*.AnomalyDetectorTest" --tests "*.WakeUpEvaluatorTest"`
  Expected: FAIL

- [ ] **Step 3: Implement `AggregationEngine.kt`, `AnomalyDetector.kt`, and `WakeUpEvaluator.kt`**

- [ ] **Step 4: Run all tests to verify pass**
  Run: `.\gradlew.bat testDebugUnitTest`
  Expected: PASS (all domain engine tests green)

- [ ] **Step 5: Commit**
  `git add -A && git commit -m "feat: implement AggregationEngine, AnomalyDetector, and WakeUpEvaluator with unit tests"`

---

### Task 4: Health Connect Client, Per-Source Record Reader & `SyncCoordinator`

**Files:**
- Create: `app/src/main/java/com/vinesh/healthprism/data/hc/HealthConnectPermissions.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/data/hc/HealthConnectDataSource.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/data/hc/HealthConnectReader.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/domain/SyncCoordinator.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/domain/SyncCoordinatorTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3 (`HealthModels`, `SourceClassifier`, `HealthPrismDao`, `PreferencesRepository`, `AggregationEngine`, `AnomalyDetector`)
- Produces:
  - `object HealthConnectPermissions`: `val metricReadPermissions: Set<String>`, `val backgroundReadPermission: String`, `val historyReadPermission: String`, `val allRequiredPermissions: Set<String>`
  - `data class RawDaySyncBundle(val metrics: List<DailyMetric>, val overnightSleeps: List<SleepSyncSignal>, val discoveredPackages: Set<String>, val skippedRecordTypes: List<String>)`
  - `interface HealthConnectDataSource`:
    - `suspend fun isAvailable(): Boolean`
    - `suspend fun getGrantedPermissions(): Set<String>`
    - `suspend fun readRangeAggregated(startDate: LocalDate, endDate: LocalDate, overrides: Map<String, SourceBucket>, zoneId: ZoneId): RawDaySyncBundle`
  - `class HealthConnectReader(context: Context) : HealthConnectDataSource`
  - `data class SyncResult(val success: Boolean, val recordsWritten: Int, val todayAnomalies: List<AnomalyAlert>, val todayOvernightSleeps: List<SleepSyncSignal>, val error: String? = null)`
  - `class SyncCoordinator(dataSource: HealthConnectDataSource, dao: HealthPrismDao, prefs: PreferencesRepository)`:
    - `suspend fun syncRecent(trigger: String, now: ZonedDateTime = ZonedDateTime.now()): SyncResult` (syncs `[yesterday, today]`, persists Room metrics + discovered packages + anomalies + sync log)
    - `suspend fun backfillHistory(now: ZonedDateTime = ZonedDateTime.now()): SyncResult` (pulls up to 180 days in 14-day chunks if `READ_HEALTH_DATA_HISTORY` granted, else 30 days)

- [ ] **Step 1: Write failing test `SyncCoordinatorTest.kt`**
  Using an in-memory fake `HealthConnectDataSource` + fake/in-memory repository wrapper:
  - Verifies `syncRecent` queries `[yesterday, today]`, writes `DailyMetricEntity` rows, records newly discovered unmapped packages into `DiscoveredSourceEntity`, runs `AnomalyDetector` against 30-day persisted history, and logs success.
  - Verifies partial permission failure (`SecurityException` on SkinTemp while Steps/Sleep/HRV succeed) still persists all granted metrics and returns `success = true`.
  - Verifies `backfillHistory` fetches 180 days in 14-day chunks when `READ_HEALTH_DATA_HISTORY` is granted, and degrades cleanly to 30 days when it is NOT granted.

- [ ] **Step 2: Run test to verify failure**
  Run: `.\gradlew.bat testDebugUnitTest --tests "*.SyncCoordinatorTest"`
  Expected: FAIL

- [ ] **Step 3: Implement `HealthConnectPermissions.kt`, `HealthConnectDataSource.kt`, `HealthConnectReader.kt`, and `SyncCoordinator.kt`**
  - `HealthConnectReader` reads each of the 12 record types inside an individual `try { ... } catch (_: SecurityException)` block, paginating via `pageToken`, attributing sleep to `endTime` date, slicing overnight vs daytime HR/HRV/SpO₂/RespRate cleanly, and grouping by `SourceClassifier.classify(record.metadata.dataOrigin.packageName, overrides)`.

- [ ] **Step 4: Run tests to verify pass**
  Run: `.\gradlew.bat testDebugUnitTest`
  Expected: PASS

- [ ] **Step 5: Commit**
  `git add -A && git commit -m "feat: add Health Connect reader and SyncCoordinator with chunked history backfill"`

---

### Task 5: Background Workers, Doze-Safe Morning Probe, Evening Alarm & Context-Aware Pings

**Files:**
- Create: `app/src/main/java/com/vinesh/healthprism/worker/PingNotificationBuilder.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/worker/ScheduleManager.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/worker/HourlySyncWorker.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/worker/HistoryBackfillWorker.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/worker/MorningWakeProbeReceiver.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/worker/EveningPingReceiver.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/worker/BootRescheduleReceiver.kt`
- Modify: `app/src/main/java/com/vinesh/healthprism/HealthPrismApp.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/worker/PingNotificationBuilderTest.kt`
- Test: `app/src/test/java/com/vinesh/healthprism/worker/ScheduleManagerTest.kt`

**Interfaces:**
- Consumes: Tasks 1–4 (`HealthModels`, `AggregationEngine`, `WakeUpEvaluator`, `SyncCoordinator`, `PreferencesRepository`)
- Produces:
  - `data class PingContent(val title: String, val summaryLine: String, val lines: List<String>, val hasAbnormalities: Boolean)`
  - `object PingNotificationBuilder`:
    - `fun buildMorningContent(cards: List<MetricComparisonCard>, anomalies: List<AnomalyAlert>): PingContent` (filters strictly to `MetricContext.MORNING`)
    - `fun buildEveningContent(cards: List<MetricComparisonCard>, anomalies: List<AnomalyAlert>): PingContent` (filters strictly to `MetricContext.EVENING`)
    - `fun ensureChannels(context: Context)` (`health_prism_morning`, `health_prism_evening`)
    - `fun postMorningPing(context: Context, content: PingContent)`
    - `fun postEveningPing(context: Context, content: PingContent)`
  - `object ScheduleManager`:
    - `fun computeNextEveningTriggerMillis(now: ZonedDateTime, targetMinutesOfDay: Int): Long`
    - `fun computeNextMorningProbeMillis(now: ZonedDateTime, windowStartMinutes: Int, windowEndMinutes: Int, alreadySentToday: Boolean, probeIntervalMinutes: Int = 20): Long`
    - `fun scheduleAll(context: Context, prefs: UserPreferences)`
    - `fun enqueueManualSync(context: Context)`
    - `fun enqueueHistoryBackfill(context: Context)`

- [ ] **Step 1: Write failing tests `PingNotificationBuilderTest.kt` and `ScheduleManagerTest.kt`**
  - `PingNotificationBuilderTest`:
    - Pass all 12 metric cards into `buildMorningContent` → output lines contain ONLY morning metrics (`Sleep`, `Overnight HRV`, `Resting HR`, `Overnight SpO₂`, `Skin Temp`, `Respiratory Rate`) and NEVER contain `Steps`, `Active Calories`, `Workouts`, `Daytime HR`, `Weight`, or `Blood Pressure`.
    - Pass all 12 metric cards into `buildEveningContent` → output lines contain ONLY evening metrics and NEVER contain `Sleep`, `HRV`, `Resting HR`, `SpO₂`, `Skin Temp`, or `Respiratory Rate`.
    - Abnormalities for the matching context appear at the top with `⚠`; single-source cards render `—` for the missing source.
  - `ScheduleManagerTest`:
    - `computeNextEveningTriggerMillis`: at `18:00` with target `22:00` → today `22:00`; at `22:05` → tomorrow `22:00`.
    - `computeNextMorningProbeMillis`: at `07:10` inside `05:00–11:30` (not sent yet) → `07:30`; if `alreadySentToday = true` → tomorrow `05:00`; at `12:00` → tomorrow `05:00`.

- [ ] **Step 2: Run tests to verify failure**
  Run: `.\gradlew.bat testDebugUnitTest --tests "*.PingNotificationBuilderTest" --tests "*.ScheduleManagerTest"`
  Expected: FAIL

- [ ] **Step 3: Implement `PingNotificationBuilder.kt`, `ScheduleManager.kt`, workers, receivers, and wire startup scheduling in `HealthPrismApp.kt`**
  - `MorningWakeProbeReceiver` launches `MorningWakeProbeWorker` (`OneTimeWorkRequest`), runs `SyncCoordinator.syncRecent`, evaluates `WakeUpEvaluator`, posts morning ping & records `lastMorningPingEpochDay` if `FIRE_NOW`, persists `firstWakeDetectedAtMs` if `WAIT_FOR_SECOND_SOURCE`, and reschedules the next Doze-safe `setAndAllowWhileIdle` alarm cleanly.
  - `EveningPingReceiver` launches `EveningPingWorker` (`OneTimeWorkRequest`), runs `SyncCoordinator.syncRecent`, checks `lastEveningPingEpochDay != today`, posts evening ping, updates `lastEveningPingEpochDay`, and schedules tomorrow's evening alarm.

- [ ] **Step 4: Run tests to verify pass**
  Run: `.\gradlew.bat testDebugUnitTest`
  Expected: PASS

- [ ] **Step 5: Commit**
  `git add -A && git commit -m "feat: add hourly sync, Doze-safe wake-up probes, configurable evening alarm, and context-aware pings"`

---

### Task 6: Modern Material 3 Compose UI (`DashboardScreen` & `SettingsScreen`)

**Files:**
- Create: `app/src/main/java/com/vinesh/healthprism/ui/theme/Theme.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/ui/SparklineChart.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/ui/Components.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/ui/DashboardViewModel.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/ui/DashboardScreen.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/ui/SettingsScreen.kt`
- Modify: `app/src/main/java/com/vinesh/healthprism/MainActivity.kt`
- Modify: `app/src/main/java/com/vinesh/healthprism/PermissionsRationaleActivity.kt`

**Interfaces:**
- Consumes: Tasks 1–5 (`HealthModels`, `AggregationEngine`, `HealthPrismDatabase`, `PreferencesRepository`, `HealthConnectPermissions`, `SyncCoordinator`, `ScheduleManager`, `PingNotificationBuilder`)
- Produces:
  - Complete single-screen Material 3 Dashboard (`Day | Week | Month` switcher, `< Date >` stepper, Permissions & Battery setup card when incomplete, pinned Abnormalities banner, flat 2-section metric list with side-by-side Samsung Sapphire vs Google Emerald cards, delta/disagreement badge, dual-line Canvas sparkline in Week/Month views).
  - Complete Settings screen (Health Connect + Background + History + Notifications + One UI Unrestricted Battery status pills & action buttons, per-metric App & Widget toggles, Morning Wake-Up config + "Test Morning Ping", Evening Ping time picker + "Test Evening Ping", Refresh interval, Abnormality sensitivity, "Backfill History Now", and Source Package Mapping with unmapped-package badge).

- [ ] **Step 1: Implement `Theme.kt`, `SparklineChart.kt`, and `Components.kt`**
  - Modern dark-first & light Material 3 palette: Samsung Sapphire (`#3B82F6`), Google Emerald (`#10B981`), Warning Amber (`#F59E0B`), Critical Rose (`#F43F5E`), clean rounded 20dp cards with subtle borders.
  - `SparklineChart`: pure Compose `Canvas` plotting dual smooth series (Samsung sapphire line + Google emerald line) handling `null` gaps gracefully without breaking path segments.

- [ ] **Step 2: Implement `DashboardViewModel.kt`, `DashboardScreen.kt`, `SettingsScreen.kt`, `MainActivity.kt`, and `PermissionsRationaleActivity.kt`**
  - Wire Health Connect permission request contract (`PermissionController.createRequestPermissionResultContract()`), Android 14+ notification permission request, One UI `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` intent, and simple 2-destination navigation (`Dashboard` ↔ `Settings` — zero tab bar!).

- [ ] **Step 3: Build & run unit tests**
  Run: `.\gradlew.bat testDebugUnitTest assembleDebug`
  Expected: PASS (`BUILD SUCCESSFUL` and all tests green)

- [ ] **Step 4: Commit**
  `git add -A && git commit -m "feat: build modern Material 3 side-by-side Dashboard and Settings screens"`

---

### Task 7: Full-Page Jetpack Glance Widget, Documentation, Verification & Public GitHub Push

**Files:**
- Create: `app/src/main/java/com/vinesh/healthprism/widget/HealthPrismWidget.kt`
- Create: `app/src/main/java/com/vinesh/healthprism/widget/HealthPrismWidgetReceiver.kt`
- Modify: `app/src/main/java/com/vinesh/healthprism/domain/SyncCoordinator.kt` (call `HealthPrismWidget().updateAll(context)` after sync)
- Modify: `app/src/main/AndroidManifest.xml` (verify widget receiver + `health_prism_widget_info.xml` wired)
- Create: `README.md`

**Interfaces:**
- Consumes: Tasks 1–6 (`HealthPrismDatabase`, `PreferencesRepository`, `AggregationEngine`, `ScheduleManager`)
- Produces:
  - Full-page resizable Glance widget (`4×5` default grid, `minWidth = 250dp`, `minHeight = 320dp`, `resizeMode = "horizontal|vertical"`): header with `HealthPrism · Today`, last sync timestamp, tap-to-refresh action (`RefreshWidgetAction`), pinned compact abnormalities strip when active, clean 3-column table (`Metric | Samsung | Google`) showing user-selected widget metrics with tinted highlight on abnormal rows, tapping header/rows opens `MainActivity`.

- [ ] **Step 1: Implement `HealthPrismWidget.kt`, `HealthPrismWidgetReceiver.kt`, and wire automatic widget update after every sync & settings change**
  - Handle empty/unpermitted state gracefully inside the widget ("Tap to connect Health Connect").

- [ ] **Step 2: Write `README.md`**
  - Overview, feature highlights, Samsung vs Google Health Connect architecture, build & sideload instructions (`.\gradlew.bat assembleDebug`, `adb install`), Galaxy S24 Ultra setup checklist (Health Connect permissions, Background Read, Historical Data, Battery → Unrestricted, adding the full-page widget).

- [ ] **Step 3: Run full verification suite & single-launcher audit**
  Run:
  - `.\gradlew.bat testDebugUnitTest assembleDebug`
  - Verify `app/build/outputs/apk/debug/app-debug.apk` exists and inspect `AndroidManifest.xml` to confirm strictly ONE `LAUNCHER` activity (`MainActivity`) and custom adaptive icon resources present.
  Expected: All unit tests PASS, `assembleDebug` SUCCEEDS with 0 errors.

- [ ] **Step 4: Commit, create public GitHub repo `vineshgowda/health-prism`, and push**
  Run:
  - `git add -A && git commit -m "feat: add full-page Glance widget and documentation"`
  - `gh repo create vineshgowda/health-prism --public --source=. --remote=origin --push --description "Side-by-side Samsung Health & Google Health dashboard, full-page hourly widget, and smart wake-up/evening pings for Android Health Connect"`
  Expected: Repo created publicly at `https://github.com/vineshgowda/health-prism` and `main` pushed cleanly.
