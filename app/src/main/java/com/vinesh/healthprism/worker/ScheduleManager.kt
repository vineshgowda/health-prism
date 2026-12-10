package com.vinesh.healthprism.worker

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.vinesh.healthprism.data.prefs.UserPreferences
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object ScheduleManager {

    private const val HOURLY_WORK_NAME = "health_prism_hourly_sync"
    private const val MANUAL_SYNC_WORK_NAME = "health_prism_manual_sync"
    private const val BACKFILL_WORK_NAME = "health_prism_history_backfill"
    private const val MORNING_PROBE_REQ_CODE = 5201
    private const val EVENING_PING_REQ_CODE = 5202
    const val MORNING_PROBE_INTERVAL_MINUTES = 20

    fun computeNextEveningTriggerMillis(now: ZonedDateTime, targetMinutesOfDay: Int): Long {
        val h = (targetMinutesOfDay / 60).coerceIn(0, 23)
        val m = (targetMinutesOfDay % 60).coerceIn(0, 59)
        val todayTarget = now.toLocalDate().atTime(LocalTime.of(h, m)).atZone(now.zone)
        val next = if (todayTarget.isAfter(now)) todayTarget else todayTarget.plusDays(1)
        return next.toInstant().toEpochMilli()
    }

    fun computeNextMorningProbeMillis(
        now: ZonedDateTime,
        windowStartMinutes: Int,
        windowEndMinutes: Int,
        alreadySentToday: Boolean,
        probeIntervalMinutes: Int = MORNING_PROBE_INTERVAL_MINUTES
    ): Long {
        val startTime = LocalTime.of((windowStartMinutes / 60).coerceIn(0, 23), (windowStartMinutes % 60).coerceIn(0, 59))
        val todayStart = now.toLocalDate().atTime(startTime).atZone(now.zone)
        val tomorrowStart = now.toLocalDate().plusDays(1).atTime(startTime).atZone(now.zone)

        if (alreadySentToday) {
            return tomorrowStart.toInstant().toEpochMilli()
        }

        val nowMin = now.hour * 60 + now.minute
        return when {
            nowMin < windowStartMinutes -> todayStart.toInstant().toEpochMilli()
            nowMin <= windowEndMinutes -> {
                val candidate = now.plusMinutes(probeIntervalMinutes.coerceAtLeast(5).toLong())
                val candidateMin = candidate.hour * 60 + candidate.minute
                if (candidate.toLocalDate() == now.toLocalDate() && candidateMin <= windowEndMinutes) {
                    candidate.toInstant().toEpochMilli()
                } else {
                    tomorrowStart.toInstant().toEpochMilli()
                }
            }
            else -> tomorrowStart.toInstant().toEpochMilli()
        }
    }

    fun scheduleAll(context: Context, prefs: UserPreferences) {
        scheduleHourlySync(context, prefs.refreshIntervalMinutes)
        scheduleMorningProbe(context, prefs)
        scheduleEveningPing(context, prefs)
    }

    fun scheduleHourlySync(context: Context, intervalMinutes: Int) {
        val clamped = intervalMinutes.coerceAtLeast(15).toLong()
        val req = PeriodicWorkRequestBuilder<HourlySyncWorker>(clamped, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            HOURLY_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            req
        )
    }

    fun scheduleMorningProbe(context: Context, prefs: UserPreferences, now: ZonedDateTime = ZonedDateTime.now()) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = morningProbePendingIntent(context)
        if (!prefs.morningPingEnabled) {
            am.cancel(pi)
            return
        }
        val today = now.toLocalDate().toEpochDay()
        val triggerAtMs = computeNextMorningProbeMillis(
            now = now,
            windowStartMinutes = prefs.morningWindowStartMinutes,
            windowEndMinutes = prefs.morningWindowEndMinutes,
            alreadySentToday = prefs.lastMorningPingEpochDay == today
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
    }

    fun scheduleEveningPing(context: Context, prefs: UserPreferences, now: ZonedDateTime = ZonedDateTime.now()) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = eveningPingPendingIntent(context)
        if (!prefs.eveningPingEnabled) {
            am.cancel(pi)
            return
        }
        val triggerAtMs = computeNextEveningTriggerMillis(now, prefs.eveningPingMinutes)
        if (am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    fun enqueueManualSync(context: Context) {
        val req = OneTimeWorkRequestBuilder<HourlySyncWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            MANUAL_SYNC_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            req
        )
    }

    fun enqueueHistoryBackfill(context: Context) {
        val req = OneTimeWorkRequestBuilder<HistoryBackfillWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            BACKFILL_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            req
        )
    }

    private fun morningProbePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MorningWakeProbeReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            MORNING_PROBE_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun eveningPingPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, EveningPingReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            EVENING_PING_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
