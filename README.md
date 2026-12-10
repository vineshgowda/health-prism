# HealthPrism

A modern, single-screen Android health dashboard and full-page hourly home-screen widget that compares **Samsung Health** (Galaxy Watch) and **Google Health / Fitbit** side-by-side using Android **Health Connect**.

100% on-device, read-only, no tab maze, no cloud accounts, and no persistent background status-bar notifications.

---

## Features

- **Side-by-Side Comparison (`Samsung` vs `Google`):** Every metric card displays both sources clearly with delta indicators and divergence badges when the two wearables disagree.
- **Zero Tab Hunting:** One clean, modern Material 3 scrollable screen split into **Overnight Recovery** and **Daytime Activity & Vitals**, plus a single **Settings** screen to toggle which metrics appear in the app and on the widget.
- **Day / Week / Month Persisted Views:** Persists daily per-source summaries locally in **Room (SQLite)** with up to **180-day Health Connect history backfill** (`READ_HEALTH_DATA_HISTORY`), powering instant Day, trailing 7-day Week, and Calendar Month views with dual-line sparklines.
- **Smart Abnormality Highlighting:** Pins clinical threshold alerts and directional **30-day rolling baseline drift** warnings (vitals & sleep only—never false-alarming on partial-day step counts or healthy upward HRV).
- **Full-Page Hourly Widget (Jetpack Glance):** Resizable 4×5 home-screen widget mirroring your selected metrics side-by-side with highlighted abnormality rows and a 1-tap `↻ Sync` button.
- **Context-Aware Morning & Evening Pings:**
  - **Smart Wake-Up Ping (Overnight metrics ONLY):** Probes via Doze-safe `AlarmManager.setAndAllowWhileIdle` during your morning window (default `05:00–11:30`), waits briefly if only one wearable has synced its overnight sleep, then pings once with **Sleep, HRV, Resting HR, SpO₂, Skin Temp, and Respiratory Rate**—never morning noise like Steps.
  - **Configurable Evening Ping (Daytime metrics ONLY):** Scheduled at **10:00 PM** by default (configurable in Settings), summarizing **Steps, Active Calories, Workouts, Daytime HR, Weight/Body Fat, and Blood Pressure**—never stale previous-night sleep metrics.

---

## Supported Health Connect Metrics

| Context | Metrics |
|---|---|
| **Morning / Overnight Recovery** | Sleep (duration + Deep/REM), Overnight HRV (RMSSD), Resting HR, Overnight SpO₂, Skin Temperature delta, Respiratory Rate, Body Temperature |
| **Evening / Daytime Activity & Vitals** | Steps, Calories Burned, Distance, Workouts / Exercise sessions, Daytime HR (avg/min/max), VO₂ Max, Basal Metabolic Rate, Floors Climbed, Hydration, Nutrition, Weight, Blood Glucose |

---

## Build & Sideload (Galaxy S24 Ultra / Android 14+)

### Prerequisites
- JDK 17+ (tested on OpenJDK 21)
- Android SDK Platform 36 (`compileSdk = 36`, `minSdk = 34`, `targetSdk = 35`)

### Build Debug APK & Run Tests
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

The APK is output to:
```text
app/build/outputs/apk/debug/app-debug.apk
```

### Install via ADB
```powershell
# Use --user 0 on Samsung One UI so ADB does not also clone the app into Dual Messenger (user 95)
adb install --user 0 -r app\build\outputs\apk\debug\app-debug.apk
```

### On-Phone Setup Checklist (Samsung One UI)
1. Open **HealthPrism** → tap **Grant Health Connect** and allow metric reads, **Read data in background**, and **Access past data**.
2. Tap **Unrestrict Battery** (or go to **Settings → Apps → HealthPrism → Battery → Unrestricted**) so hourly refreshes and morning/evening pings are not throttled by One UI.
3. In **Settings**, tap **Allow Ping Notifications**, pick which metrics you want in the **App** and **Widget**, and adjust your **Evening Ping Time** (default `22:00`).
4. Long-press your home screen → **Widgets → HealthPrism** → drag onto a full page and resize as desired.
5. *(Optional)* If Health Connect receives data from a renamed package or third-party scale/cuff, open **Settings → Health Connect Source Mapping** to assign it to Samsung or Google in one tap.

---

## Architecture

- **UI:** Jetpack Compose (Material 3) + custom Canvas dual-line sparklines (`ui/`)
- **Widget:** Jetpack Glance `1.1.1` full-page resizable AppWidget (`widget/`)
- **Data:** AndroidX Health Connect `1.1.0` (`data/hc/`), Room SQLite `2.7.0` (`data/db/`), Jetpack DataStore (`data/prefs/`)
- **Domain:** Pure Kotlin unit-tested `AggregationEngine`, `AnomalyDetector`, `WakeUpEvaluator`, `SourceClassifier`, `SyncCoordinator` (`domain/`)
- **Background:** `WorkManager` hourly sync & chunked history backfill + Doze-safe `AlarmManager` morning wake probes & evening summary alarm (`worker/`)

---

## License

MIT — see [LICENSE](LICENSE).
