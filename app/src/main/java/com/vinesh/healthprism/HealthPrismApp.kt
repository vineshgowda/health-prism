package com.vinesh.healthprism

import android.app.Application
import androidx.glance.appwidget.updateAll
import com.vinesh.healthprism.data.db.HealthPrismDatabase
import com.vinesh.healthprism.data.hc.HealthConnectReader
import com.vinesh.healthprism.data.prefs.PreferencesRepository
import com.vinesh.healthprism.domain.SyncCoordinator
import com.vinesh.healthprism.widget.HealthPrismWidget
import com.vinesh.healthprism.worker.PingNotificationBuilder
import com.vinesh.healthprism.worker.ScheduleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class HealthPrismApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: HealthPrismDatabase by lazy { HealthPrismDatabase.getInstance(this) }
    val preferences: PreferencesRepository by lazy { PreferencesRepository(this) }
    val healthConnectReader: HealthConnectReader by lazy { HealthConnectReader(this) }

    @Volatile
    var widgetUpdater: (suspend () -> Unit)? = null

    val syncCoordinator: SyncCoordinator by lazy {
        SyncCoordinator(
            dataSource = healthConnectReader,
            dao = database.dao(),
            prefs = preferences,
            onSyncComplete = { widgetUpdater?.invoke() }
        )
    }

    override fun onCreate() {
        super.onCreate()
        widgetUpdater = {
            runCatching { HealthPrismWidget().updateAll(this@HealthPrismApp) }
        }
        PingNotificationBuilder.ensureChannels(this)
        appScope.launch {
            val prefs = preferences.current()
            ScheduleManager.scheduleAll(this@HealthPrismApp, prefs)
        }
    }
}
