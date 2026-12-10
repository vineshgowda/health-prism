package com.vinesh.healthprism.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vinesh.healthprism.HealthPrismApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val app = context.applicationContext as? HealthPrismApp ?: return@launch
                    val prefs = app.preferences.current()
                    ScheduleManager.scheduleAll(context.applicationContext, prefs)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
