# HealthPrism — Dual Health Dashboard Design Spec

- **Date:** 2026-12-10
- **Target Device:** Samsung Galaxy S24 Ultra (Android 14+, One UI)
- **Wearables & Sources:** Samsung Galaxy Watch 9 (Samsung Health) + Fitbit Air (Google Health Premium), both syncing to Android **Health Connect**
- **Repository (Assistant call — rename if desired):** Public GitHub repo `vineshgowda/health-prism` at `c:\Users\vines\Projects\SamsungGoogleHealthDashboard\health-prism` (isolated from `fit3-whatsapp-bridge`)

---

## 1. Intent & Why

Checking daily health currently means opening **two** separate apps (Samsung Health and Google Health) and digging through Samsung Health's multi-tab layout just to get a complete overview. **HealthPrism** replaces that daily routine with:

1. **One flat, modern Material 3 dashboard** that puts **Samsung Health** and **Google Health / Fitbit** numbers **side-by-side** on every metric card—zero tab hunting.
2. **A full-page home-screen widget** refreshing hourly that is rich enough to glance at without opening an app.
3. **Long-term persistence (Day / Week / Month)** so daily, weekly, and monthly aggregates are instant and survive beyond Health Connect's 30-day default window.
4. **Context-aware smart notifications:**
   - A **Morning Wake-Up Ping** containing *only* overnight/recovery metrics (Sleep, HRV, Resting HR, SpO₂, Skin Temp, Respiratory Rate)—never morning noise like Steps.
   - A configurable **Evening Ping** (default 10:00 PM) containing *only* daytime metrics (Steps, Active Calories, Workouts, Daytime HR, Weight/Body Comp, Blood Pressure)—never stale previous-night sleep metrics.
5. **Prominent abnormality highlighting** using both clinical bounds and personal 30-day rolling baselines.

---

## 2. Goals, Non-Goals, and Anti-Goals

### Goals
- Read all supported metrics strictly from Android **Health Connect**, preserving `DataOrigin` so Samsung Health and Google Health / Fitbit appear side-by-side.
- Persist daily per-source summaries locally in **Room (SQLite)** with automatic historical backfill (`READ_HEALTH_DATA_HISTORY`) so **Day**, **Week**, and **Month** views load instantaneously and retain data indefinitely.
- Provide a modern Material 3 Compose dashboard with a pinned **Abnormalities Banner**, **Day / Week / Month** range switcher, side-by-side metric cards (with compact trend sparklines in Week/Month views), and a clean **Settings** screen to choose visible metrics and configure pings.
- Provide a **full-page Jetpack Glance home-screen widget** updating roughly hourly via WorkManager (plus a tap-to-refresh control).
- Implement **clever wake-up detection** for the morning ping and a configurable **evening summary ping** (default `22:00`).
- Publish the clean codebase to a new **public** GitHub repository under `vineshgowda`.

### Non-Goals
- No proprietary vendor SDKs (no manual Samsung Health Data SDK `.aar`, no Google Health cloud OAuth, no screenshot OCR). Strictly pure Health Connect.
- Strictly **read-only**—never writes or modifies Health Connect records.
- No cloud backend, user accounts, or external analytics; 100% on-device local storage.
- No Play Store distribution (sideloaded personal build via Gradle/ADB).

### Anti-Goals
- **No tab maze:** The app has one main scrollable dashboard screen plus a Settings screen (and an optional metric detail bottom sheet on tap). Never bury metrics behind nested navigation tabs.
- **No irrelevant ping noise:** Never show Steps/Active Calories in the Morning Wake-Up Ping; never show last night's Sleep/Overnight SpO₂ in the 10 PM Evening Ping.
- **No silent data loss on partial sync:** If only one of Samsung Health or Google Health has synced a metric so far, display the available value cleanly and mark the other side `—` (never drop the card).

---

## 3. Technical Constraints

- **Platform & SDK:** Android 14+ (`minSdk = 34`, `compileSdk = 36`, `targetSdk = 35` — `compileSdk = 36` is required by `androidx.health.connect:connect-client:1.1.0`).
- **Health Connect Permissions:**
  - Read permissions for all 12 supported metric record types.
  - `android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND` for hourly WorkManager & wake-up syncs while closed.
  - `android.permission.health.READ_HEALTH_DATA_HISTORY` for backfilling >30 days of historical data on initial sync (gracefully falls back to 30 days if not granted).
- **One UI Background Execution:** Samsung One UI aggressively throttles background work unless battery usage is set to **Unrestricted**. Settings will include a live status badge + 1-tap shortcut to battery optimization settings.
- **Evening Exact Timing:** Uses `AlarmManager` (`setAndAllowWhileIdle` / `SCHEDULE_EXACT_ALARM` when permitted) + `BOOT_COMPLETED` receiver so the 10 PM ping fires reliably on time and survives phone reboots.
- **Source Package Mapping:**
  - **Samsung bucket:** `com.sec.android.app.shealth` (default)
  - **Google / Fitbit bucket:** `com.fitbit.FitbitMobile`, `com.google.android.apps.fitness`, `com.google.android.apps.healthdata` (defaults)
  - *Assistant call — Unmapped (`OTHER`) sources:* Dashboard cards, Glance widget rows, Morning/Evening pings, and `AnomalyDetector` remain strictly 2-source (**Samsung** vs. **Google**) so the side-by-side UI stays clean. Any newly discovered unmapped Health Connect origin package is recorded and surfaced as a subtle badge in **Settings → Source Mapping**, where the user can map it into `Samsung`, `Google`, or `Ignore` in one tap (re-syncing its records into the assigned bucket).

---

## 4. Approaches Considered

| Approach | Summary | Trade-offs |
|---|---|---|
| **1. Native Android (Kotlin + Jetpack Compose Material 3 + Jetpack Glance + Health Connect SDK 1.1 + Room + DataStore + WorkManager)** *(Selected)* | First-class Kotlin Android app with modern Material 3 UI, full-page Glance widget, official Health Connect coroutines client, local SQLite persistence, and reliable background workers/alarms. | Android-only (ideal for Galaxy S24 Ultra); requires standard Gradle build (Java 21 + Android SDK already installed on dev machine). |
| **2. Flutter / React Native + Native Bridge** | Cross-platform UI with Kotlin platform channels for Health Connect, Glance widgets, and background scheduling. | Still requires writing all hard parts (Health Connect background reads, Glance widget, WorkManager/AlarmManager) in native Kotlin—extra complexity with zero benefit for a single-device Android app. |
| **3. Minimal No-Gradle Java APK (RemoteViews)** | Lightweight raw `aapt2`/`d8` build like `fit3-whatsapp-bridge`. | Cannot cleanly use Kotlin-first Health Connect SDK, Jetpack Glance full-page widget layouts, Room persistence, or modern Material 3 Compose charts/UI. |

**Decision:** **Approach 1 (Native Kotlin + Compose Material 3 + Glance + Room + Health Connect 1.1)** — confirmed by user.

---

## 5. Product Design & Behavior

### 5.1 Metric Catalog & Time-of-Day Context

Every metric belongs to a context (`MORNING` vs `EVENING`) that drives which notifications include it (on the Dashboard itself, all enabled metrics are visible, grouped cleanly into **Morning / Overnight Recovery** and **Daytime Activity & Vitals** sections so everything is visible in one flat scroll):

| # | Metric | Health Connect Record | Context | Unit / Display | Aggregation (Week / Month) |
|---|---|---|---|---|---|
| 1 | **Sleep** | `SleepSessionRecord` | `MORNING` | `7h 24m` (+ Deep/REM breakdown) | Daily avg + min/max |
| 2 | **Overnight HRV** | `HeartRateVariabilityRmssdRecord` | `MORNING` | `54 ms` (overnight avg) | Period avg + min/max |
| 3 | **Resting HR** | `RestingHeartRateRecord` | `MORNING` | `56 bpm` | Period avg + min/max |
| 4 | **Overnight SpO₂** | `OxygenSaturationRecord` | `MORNING` | `97%` (avg / min) | Period avg + lowest min |
| 5 | **Skin Temp** | `SkinTemperatureRecord` | `MORNING` | `+0.2 °C` (baseline delta) | Period avg delta + max abs |
| 6 | **Respiratory Rate** | `RespiratoryRateRecord` | `MORNING` | `14.8 br/m` | Period avg + min/max |
| 7 | **Steps** | `StepsRecord` | `EVENING` | `8,420` | Daily avg + period total |
| 8 | **Active Calories** | `ActiveCaloriesBurnedRecord` | `EVENING` | `540 kcal` | Daily avg + period total |
| 9 | **Workouts** | `ExerciseSessionRecord` | `EVENING` | `45 min (1)` | Total sessions + total min |
| 10 | **Daytime HR** | `HeartRateRecord` | `EVENING` | `72 bpm` (min–max) | Period avg + min–max |
| 11 | **Weight / Body Fat** | `WeightRecord`, `BodyFatRecord` | `EVENING` | `74.2 kg · 18.1%` | Period avg + start→end delta |
| 12 | **Blood Pressure** | `BloodPressureRecord` | `EVENING` | `118/76 mmHg` | Period avg + max |

*Assistant call — Sleep Date Attribution:* Any `SleepSessionRecord` whose `endTime` falls on calendar date `D` (e.g., slept 23:30 Dec 9 → woke 06:50 Dec 10) is attributed to date **`D`** (Dec 10), matching how users read "today's sleep." Short naps (< 90 min ending between 11:30 and 22:00) are excluded from the overnight wake-up trigger but still included in total daily sleep.

*Assistant call — Overnight vs. Daytime HR/HRV/SpO₂ slicing:* For `HRV`, `SpO₂`, and `RespiratoryRate`, if an overnight sleep window exists for date `D`, prioritize samples inside `[sleepStart, sleepEnd]` (falling back to `[00:00, 10:00]` or full day if no sleep session exists). For `Daytime HR`, use samples from `[wakeTime or 07:00, 23:59]`.

---

### 5.2 Persistence & Day / Week / Month Aggregation

- **Local Room Database (`health_prism.db`)** — single source of truth for the UI, widget, abnormality baselines, and pings:
  - `daily_metric_summaries`:
    - Primary Key: `(epochDay: Long, metricType: String, source: String)` where `source ∈ {SAMSUNG, GOOGLE, OTHER}`
    - Columns: `primaryValue: Double`, `secondaryValue: Double?` (e.g., diastolic BP, body fat %, or deep+REM mins), `minValue: Double?`, `maxValue: Double?`, `sampleCount: Int`, `metadataJson: String?` (e.g., sleep stage minutes `{deep, rem, light, awake}` or workout count), `sourceUpdatedAtMs: Long`, `syncedAtMs: Long`
  - `anomaly_events`:
    - Columns: `id`, `epochDay`, `metricType`, `source`, `severity (WARNING | CRITICAL)`, `reasonType (CLINICAL | BASELINE_DRIFT)`, `title`, `detail`, `observedValue`, `baselineMean`, `createdAtMs`, `dismissed`
  - `sync_history`:
    - Columns: `id`, `timestampMs`, `trigger (HOURLY | MANUAL | WAKEUP_CHECK | EVENING_PING | BACKFILL)`, `recordsProcessed`, `status`, `errorMessage`
- **User Preferences (`DataStore<Preferences>`):**
  - Enabled metrics set (independent toggles for **Dashboard** and **Widget**, defaulting to top 8 core metrics on widget and all 12 on dashboard — assistant call).
  - Morning Wake-Up Ping: `enabled` (default `true`), `windowStart` (`05:00`), `windowEnd` (`11:30`), `syncWaitMinutes` (`20`), `fallbackTime` (`09:30`), `lastMorningPingEpochDay`.
  - Evening Ping: `enabled` (default `true`), `eveningTime` (`22:00`), `lastEveningPingEpochDay`.
  - Abnormality sensitivity (`RELAXED 2.5σ`, `STANDARD 2.0σ` [default], `SENSITIVE 1.5σ`).
  - Refresh interval (`60 min` default; configurable `30 / 60 / 120 min`).
  - Custom package-to-source overrides.
- **Sync & Backfill Strategy:**
  - **Initial Backfill:** On first permission grant (and via a "Re-sync History" button in Settings), a background `WorkManager` job pulls up to **180 days** (6 months) in 14-day chunks if `READ_HEALTH_DATA_HISTORY` is granted (or **30 days** otherwise), populating `daily_metric_summaries`.
  - **Hourly Refresh:** Periodic `WorkManager` job (default 60 min) re-aggregates `[yesterday, today]` from Health Connect into Room, recomputes today's anomalies, updates the Glance widget, and runs the wake-up evaluator if within the morning window.
- **Time-Range Views on Dashboard:**
  - **Day:** Selected calendar day (default Today) with `<` `>` date navigation. Shows exact Samsung vs. Google values + delta chip.
  - **Week:** Trailing 7-day window (e.g. `Dec 4 – Dec 10`) with `<` `>` week stepping. Shows Samsung vs. Google period avg (and total for additive metrics) + dual-line mini sparkline.
  - **Month:** Calendar month (e.g. `December 2026`, `November 2026`) with `<` `>` month stepping. Shows Samsung vs. Google monthly avg (and total for additive metrics) + dual-line mini sparkline + days-tracked count (e.g., `24/30d`).

---

### 5.3 Abnormality Highlighting & Source Disagreement

Evaluated per `(metricType, source)` (for `SAMSUNG` and `GOOGLE`) on today's data after every sync.

*Assistant call — Adverse-direction & vitals-only anomaly rules:* Cumulative daytime activity counters (**Steps, Active Calories, Workouts**) are excluded from health abnormality alerts so partial-day totals at 8 AM or noon never trigger false alarms. Baseline drift flags **adverse physiological directions only** (e.g., an unusually *high* HRV or longer weekend sleep is never flagged as a warning):

1. **Clinical Thresholds (immediate, even on Day 1):**
   - SpO₂ avg < 94% (`WARNING`) or < 90% (`CRITICAL`)
   - Resting HR > 90 or < 45 bpm (`WARNING`), > 100 or < 40 (`CRITICAL`)
   - Respiratory Rate > 21 or < 10 br/min (`WARNING`)
   - Skin Temp delta ≥ +0.8°C (`WARNING`) or ≥ +1.2°C (`CRITICAL`)
   - Blood Pressure ≥ 135/85 (`WARNING`) or ≥ 145/95 (`CRITICAL`)
   - Overnight Sleep < 5.0h (`WARNING`)
2. **Personal 30-Day Rolling Baseline Drift** (active once ≥ 7 days of Room history exist for that `(metricType, source)`):
   - Computes 30-day rolling mean `μ` and standard deviation `σ` from `daily_metric_summaries` (excluding today), with configurable sensitivity `k` (`1.5σ` Sensitive / `2.0σ` Standard [default] / `2.5σ` Relaxed).
   - Directional rules (must exceed *both* `k · σ` and a practical floor):
     - **Overnight HRV:** Low only (`x < μ - k·σ` and ≥ 20% below `μ`)
     - **Overnight SpO₂:** Low only (`x < μ - k·σ` and ≥ 2% below `μ`)
     - **Overnight Sleep:** Short only (`x < μ - k·σ` and ≥ 90 min shorter than `μ`)
     - **Resting HR:** Both directions (`|x - μ| > k·σ` and ≥ 5 bpm shift)
     - **Skin Temp Delta:** Both directions (`|x - μ| > k·σ` and ≥ 0.5°C shift)
     - **Respiratory Rate:** Both directions (`|x - μ| > k·σ` and ≥ 2.5 br/min shift)
     - **Daytime HR:** Both directions (`|x - μ| > k·σ` and ≥ 10 bpm shift, only once ≥ 3 samples exist today)
     - **Blood Pressure:** High only (systolic ≥ `μ + 12` or diastolic ≥ `μ + 8` mmHg)
     - **Weight:** Sudden shift (`|x - μ| ≥ 2.0 kg`)
3. **Side-by-Side Source Disagreement Chip (informational, non-alarming):**
   - Neutral amber/slate badge on the card when Samsung and Google differ significantly on the same period (e.g., >15% on Steps/Calories, >45 min on Sleep, >8 bpm on RHR, >15 ms on HRV) so you immediately notice device divergence.

---

### 5.4 Clever Morning Wake-Up Ping & Configurable Evening Ping

#### Morning Wake-Up Ping (Overnight Metrics ONLY)
- **Goal:** Ping you shortly after you actually wake up—not at a rigid 7 AM alarm while you're sleeping in, not before both watches have synced, with **zero persistent foreground-service notification**, and never more than once per day.
- **How the Wake-Up Detector works (*Assistant call — Doze-safe, zero-persistent-notification scheduling*):**
  1. **Active Morning Monitoring:** When `lastMorningPingEpochDay != today` and current time is inside `[windowStart (05:00), windowEnd (11:30)]`:
     - Uses `AlarmManager.setAndAllowWhileIdle()` to schedule a lightweight **morning probe every 20 minutes** starting at `windowStart` (chaining the next 20-min alarm only while `lastMorningPingEpochDay != today` and still before `windowEnd`, and stopping immediately once the morning ping fires). On Android 14+, this works reliably through Doze with **no persistent foreground notification** and no static `ACTION_USER_PRESENT` restriction.
     - Also runs as part of the hourly `WorkManager` sync and whenever the user opens the app or taps refresh in the morning.
  2. **Wake-Up Confirmation Rules:**
     - Query Health Connect for overnight `SleepSessionRecord`s ending on `today` with duration ≥ 3 hours (from Samsung and/or Google).
     - **Both sources synced sleep ending today:** Fire the Morning Ping immediately!
     - **Only one source synced sleep (ended at `T_end`):** Record `firstWakeDetectedAt` and wait `syncWaitMinutes` (default **20 min**) from `max(T_end, firstWakeDetectedAt)` so the second watch/app has time to sync its overnight data—then fire!
     - **Fallback (no sleep record found):** At `fallbackTime` (default **09:30**), if *any* overnight vital exists for today (HRV, RHR, SpO₂, Skin Temp, Resp Rate), fire the Morning Ping with whatever arrived; if zero overnight data exists at all, skip silently (no empty nag notification).
- **Morning Ping Content (`CHANNEL_MORNING`):**
  - Only `MORNING` metrics that are enabled in Settings: **Sleep, HRV, Resting HR, SpO₂, Skin Temp, Respiratory Rate**.
  - Explicitly **omits** Steps, Active Calories, Workouts, Daytime HR.
  - Expanded notification (`BigTextStyle` / `InboxStyle`) shows any overnight abnormality first (`⚠ RHR 68 (+9 vs avg)`), then compact side-by-side lines:
    - `Sleep: Sam 7h 18m | Goo 7h 05m`
    - `HRV: Sam 52 ms | Goo 58 ms`
    - `RHR: Sam 56 | Goo 55 bpm`
    - `SpO₂: Sam 97% | Goo 98%`

#### Evening Summary Ping (Daytime Metrics ONLY)
- **Schedule:** Exact user-configured time (default **`22:00` / 10:00 PM**), toggleable in Settings. Scheduled via `AlarmManager` (`setAndAllowWhileIdle` / exact alarm) and rescheduled automatically on `BOOT_COMPLETED` and time/settings changes.
- **Behavior:** Runs an immediate fresh Health Connect sync for today, updates Room & widget, then posts **one** notification (`CHANNEL_EVENING`) if `lastEveningPingEpochDay != today`.
- **Evening Ping Content:**
  - Only `EVENING` metrics that are enabled in Settings: **Steps, Active Calories, Workouts, Daytime HR, Weight/Body Comp (if logged today), Blood Pressure (if logged today)**.
  - Explicitly **omits** last night's Sleep, Overnight HRV, Overnight SpO₂, Skin Temp, Respiratory Rate.
  - Shows any daytime abnormality first, followed by compact side-by-side lines:
    - `Steps: Sam 9,420 | Goo 9,105`
    - `Active Cal: Sam 610 | Goo 575 kcal`
    - `Workouts: Sam 45m | Goo 42m`
    - `Day HR: Sam 71 | Goo 73 bpm`

---

### 5.5 UI & Full-Page Widget Sketches

#### Main Dashboard (Single Flat Scrollable Screen — Modern Dark/Light Material 3)
```text
┌──────────────────────────────────────────┐
│ HealthPrism          ↻ 18:00   ⚙ Settings│
│ [   Day   ] [  Week  ] [  Month  ]       │
│  ◀  Thu, Dec 10  ▶                       │
├──────────────────────────────────────────┤
│ ⚠ 2 Abnormalities Today                  │
│ • Resting HR (Samsung): 68 bpm (+9 avg)  │
│ • Overnight SpO₂ (Google): 93% (< 94%)   │
├──────────────────────────────────────────┤
│ OVERNIGHT RECOVERY                       │
│ ┌──────────────────────────────────────┐ │
│ │ Sleep                         Δ 13m  │ │
│ │  [S] Samsung     │  [G] Google       │ │
│ │   7h 18m         │   7h 05m          │ │
│ │   Deep 1h12 · REM 1h40               │ │
│ └──────────────────────────────────────┘ │
│ ┌──────────────────────────────────────┐ │
│ │ Resting HR              ⚠ +9 vs avg  │ │
│ │  [S] 68 bpm ▲    │  [G] 61 bpm       │ │
│ └──────────────────────────────────────┘ │
│ ┌──────────────────────────────────────┐ │
│ │ Overnight HRV                        │ │
│ │  [S] 52 ms       │  [G] 58 ms        │ │
│ └──────────────────────────────────────┘ │
│                                          │
│ DAYTIME ACTIVITY & VITALS                │
│ ┌──────────────────────────────────────┐ │
│ │ Steps                         Δ 315  │ │
│ │  [S] 9,420       │  [G] 9,105        │ │
│ │  (In Week/Month: dual sparkline +    │ │
│ │   Avg 8.9k/d · Total 62.3k)          │ │
│ └──────────────────────────────────────┘ │
└──────────────────────────────────────────┘
```

#### Full-Page Home-Screen Widget (Jetpack Glance — 4×5 / 5×6 Resizable)
```text
┌──────────────────────────────────────────┐
│ HealthPrism · Today           ↻ 18:00    │
│ ⚠ RHR 68 bpm (+9) · SpO₂ 93%             │
├──────────────────────────────────────────┤
│ Metric        │ Samsung    │ Google      │
│ ──────────────┼────────────┼──────────── │
│ Sleep         │ 7h 18m     │ 7h 05m      │
│ HRV           │ 52 ms      │ 58 ms       │
│ Resting HR ⚠  │ 68 bpm     │ 61 bpm      │
│ SpO₂       ⚠  │ 97%        │ 93%         │
│ Skin Temp     │ +0.1°C     │ +0.2°C      │
│ Steps         │ 9,420      │ 9,105       │
│ Active Cal    │ 610 kcal   │ 575 kcal    │
│ Workouts      │ 45m (1)    │ 42m (1)     │
└──────────────────────────────────────────┘
```
*(Widget shows the user's chosen widget metrics, highlights abnormal rows in tinted red/amber, supports tapping ↻ to trigger an immediate background refresh, and tapping any row/header opens the app.)*

#### Settings Screen (Single Scrollable Screen)
- **Permissions & Health Status:** Health Connect access, Background Read, Historical Data, Notifications, Unrestricted Battery (each with status pill + 1-tap action).
- **Dashboard & Widget Metrics:** Checklist of all 12 metrics with independent toggles for **App** and **Widget** visibility.
- **Morning Wake-Up Ping:** Enable toggle, Wake Window (`05:00 – 11:30`), Sync Wait Buffer (`20 min`), Fallback Time (`09:30`), "Send Test Morning Ping" button.
- **Evening Ping:** Enable toggle, Time Picker (`22:00`), "Send Test Evening Ping" button.
- **Sync & Abnormalities:** Hourly refresh interval (`30 / 60 / 120 min`), Abnormality Sensitivity (`Relaxed / Standard / Sensitive`), "Backfill History Now" button, Source Package Mapping inspector.

---

## 6. Architecture & Package Layout (Builder Notes)

Left to the builder to refine cleanly during planning:
- **App ID:** `com.vinesh.healthprism`
- **Architecture:** Clean single-module Kotlin Android app (`app/`) organized by feature/layer:
  - `data/hc/` — `HealthConnectClient` wrapper, permission catalog, origin-to-source classifier, daily aggregator per record type.
  - `data/db/` — Room database (`HealthPrismDatabase`, `DailyMetricEntity`, `AnomalyEventEntity`, `SyncLogEntity`, DAOs).
  - `data/prefs/` — `PreferencesRepository` (Jetpack DataStore).
  - `domain/` — `AnomalyDetector` (pure Kotlin, heavily unit-tested), `WakeUpEvaluator` (pure Kotlin, heavily unit-tested), `AggregationEngine` (Day/Week/Month rollups, unit-tested), `SyncCoordinator`.
  - `worker/` — `HourlySyncWorker`, `HistoryBackfillWorker`, `MorningWakeProbeReceiver` + `MorningWakeProbeWorker` (20-min Doze-safe `AlarmManager.setAndAllowWhileIdle` window probes), `EveningPingReceiver` + `BootRescheduleReceiver`, `PingNotificationBuilder`.
  - `ui/` — Compose Material 3 theme (dynamic color + sleek dark/light health palette), `DashboardScreen`, `SettingsScreen`, `OnboardingPermissionsCard`, `SparklineChart` (Canvas).
  - `widget/` — `HealthPrismWidget` (Jetpack Glance `GlanceAppWidget` + `GlanceAppWidgetReceiver` + refresh `ActionCallback`).
- **Testing:** JVM unit tests (JUnit 5 / JUnit 4) covering `AnomalyDetector`, `WakeUpEvaluator`, `AggregationEngine` (Day/Week/Month + sleep-date attribution + source splitting), and `PingNotificationBuilder` metric filtering (verifying morning ping NEVER includes evening metrics and evening ping NEVER includes morning metrics), plus full Gradle `assembleDebug` verification.
- **Git & GitHub:** Initialize fresh git repo inside `c:\Users\vines\Projects\SamsungGoogleHealthDashboard\health-prism`, create public GitHub repo `vineshgowda/health-prism` via `gh repo create`, and push all commits cleanly with a clear `README.md` (including S24 Ultra Health Connect + Unrestricted Battery setup instructions).
