package com.vinesh.healthprism

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vinesh.healthprism.data.hc.HealthConnectPermissions
import com.vinesh.healthprism.ui.DashboardScreen
import com.vinesh.healthprism.ui.DashboardViewModel
import com.vinesh.healthprism.ui.SettingsScreen
import com.vinesh.healthprism.ui.theme.HealthPrismTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DashboardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            HealthPrismTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                var showSettings by rememberSaveable { mutableStateOf(false) }

                val hcPermissionLauncher = rememberLauncherForActivityResult(
                    contract = PermissionController.createRequestPermissionResultContract()
                ) {
                    viewModel.refreshPermissionsAndSyncIfReady()
                }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissionsAndSyncIfReady()
                }

                fun openBatterySettings() {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    runCatching { startActivity(intent) }.onFailure {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                }

                if (showSettings) {
                    SettingsScreen(
                        state = state,
                        onBack = { showSettings = false },
                        onRequestPermissions = {
                            hcPermissionLauncher.launch(HealthConnectPermissions.allRequiredPermissions)
                        },
                        onRequestNotificationPermission = {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        onOpenBatterySettings = ::openBatterySettings,
                        onToggleDashboardMetric = viewModel::toggleDashboardMetric,
                        onToggleWidgetMetric = viewModel::toggleWidgetMetric,
                        onSetMorningPingEnabled = viewModel::setMorningPingEnabled,
                        onSetMorningWindow = viewModel::setMorningWindow,
                        onSetMorningSyncWait = viewModel::setMorningSyncWait,
                        onSetMorningFallback = viewModel::setMorningFallback,
                        onTestMorningPing = viewModel::sendTestMorningPing,
                        onSetEveningPingEnabled = viewModel::setEveningPingEnabled,
                        onSetEveningPingTime = viewModel::setEveningPingTime,
                        onTestEveningPing = viewModel::sendTestEveningPing,
                        onSetRefreshInterval = viewModel::setRefreshInterval,
                        onSetSensitivity = viewModel::setSensitivity,
                        onBackfillHistory = viewModel::triggerBackfill,
                        onSetSourceOverride = viewModel::setSourceOverride
                    )
                } else {
                    DashboardScreen(
                        state = state,
                        onSelectRange = viewModel::selectRange,
                        onStepDate = viewModel::stepDate,
                        onJumpToday = viewModel::jumpToToday,
                        onRefresh = { viewModel.syncNow("MANUAL") },
                        onOpenSettings = { showSettings = true },
                        onRequestPermissions = {
                            hcPermissionLauncher.launch(HealthConnectPermissions.allRequiredPermissions)
                        },
                        onOpenBatterySettings = ::openBatterySettings,
                        onClearToast = viewModel::clearToast
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionsAndSyncIfReady()
    }
}
