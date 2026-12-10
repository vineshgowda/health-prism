package com.vinesh.healthprism.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vinesh.healthprism.domain.SourceClassifier
import com.vinesh.healthprism.domain.model.MetricContext
import com.vinesh.healthprism.domain.model.MetricType
import com.vinesh.healthprism.domain.model.SensitivityLevel
import com.vinesh.healthprism.domain.model.SourceBucket
import com.vinesh.healthprism.ui.theme.PrismColors

@Composable
fun SettingsScreen(
    state: DashboardUiState,
    onBack: () -> Unit,
    onRequestPermissions: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onToggleDashboardMetric: (MetricType, Boolean) -> Unit,
    onToggleWidgetMetric: (MetricType, Boolean) -> Unit,
    onSetMorningPingEnabled: (Boolean) -> Unit,
    onSetMorningWindow: (Int, Int) -> Unit,
    onSetMorningSyncWait: (Int) -> Unit,
    onSetMorningFallback: (Int) -> Unit,
    onTestMorningPing: () -> Unit,
    onSetEveningPingEnabled: (Boolean) -> Unit,
    onSetEveningPingTime: (Int) -> Unit,
    onTestEveningPing: () -> Unit,
    onSetRefreshInterval: (Int) -> Unit,
    onSetSensitivity: (SensitivityLevel) -> Unit,
    onBackfillHistory: () -> Unit,
    onSetSourceOverride: (String, SourceBucket?) -> Unit
) {
    val context = LocalContext.current
    val prefs = state.preferences

    fun showTimePicker(currentMinutes: Int, onPicked: (Int) -> Unit) {
        val h = (currentMinutes / 60).coerceIn(0, 23)
        val m = (currentMinutes % 60).coerceIn(0, 59)
        TimePickerDialog(context, { _, pickedH, pickedM ->
            onPicked(pickedH * 60 + pickedM)
        }, h, m, true).show()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "top_bar") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            // 1. System & Permissions
            item(key = "permissions_card") {
                SettingsCard(title = "HEALTH CONNECT & SYSTEM") {
                    PermRow(
                        label = "Health Connect Metrics",
                        value = "${state.permissionStatus.grantedMetricCount}/${state.permissionStatus.totalMetricCount}",
                        ok = state.permissionStatus.grantedMetricCount == state.permissionStatus.totalMetricCount
                    )
                    PermRow(
                        label = "Background Hourly Reads",
                        value = if (state.permissionStatus.backgroundGranted) "OK" else "NEEDED",
                        ok = state.permissionStatus.backgroundGranted
                    )
                    PermRow(
                        label = "Historical Data (>30d)",
                        value = if (state.permissionStatus.historyGranted) "180d" else "30d",
                        ok = state.permissionStatus.historyGranted
                    )
                    PermRow(
                        label = "One UI Unrestricted Battery",
                        value = if (state.permissionStatus.batteryUnrestricted) "OK" else "RESTRICTED",
                        ok = state.permissionStatus.batteryUnrestricted
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRequestPermissions) {
                            Text("Health Permissions")
                        }
                        OutlinedButton(onClick = onOpenBatterySettings) {
                            Text("Battery")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = onRequestNotificationPermission) {
                        Text("Allow Ping Notifications")
                    }
                }
            }

            // 2. Morning Wake-Up Ping
            item(key = "morning_ping_card") {
                SettingsCard(title = "MORNING WAKE-UP PING (OVERNIGHT METRICS ONLY)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Smart Wake-Up Briefing", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Sleep, HRV, RHR, SpO₂, Skin Temp, Resp Rate — never Steps",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.morningPingEnabled,
                            onCheckedChange = onSetMorningPingEnabled
                        )
                    }

                    if (prefs.morningPingEnabled) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        TimeSettingRow(
                            label = "Wake Window Start",
                            value = formatMinutesAsClock(prefs.morningWindowStartMinutes),
                            onClick = { showTimePicker(prefs.morningWindowStartMinutes) { onSetMorningWindow(it, prefs.morningWindowEndMinutes) } }
                        )
                        TimeSettingRow(
                            label = "Wake Window End",
                            value = formatMinutesAsClock(prefs.morningWindowEndMinutes),
                            onClick = { showTimePicker(prefs.morningWindowEndMinutes) { onSetMorningWindow(prefs.morningWindowStartMinutes, it) } }
                        )
                        TimeSettingRow(
                            label = "Fallback Time (if no sleep logged)",
                            value = formatMinutesAsClock(prefs.morningFallbackMinutes),
                            onClick = { showTimePicker(prefs.morningFallbackMinutes, onSetMorningFallback) }
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("Wait for 2nd watch sync", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(10, 20, 30).forEach { mins ->
                                FilterChip(
                                    selected = prefs.morningSyncWaitMinutes == mins,
                                    onClick = { onSetMorningSyncWait(mins) },
                                    label = { Text("${mins}m") }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = onTestMorningPing) {
                            Text("Send Test Morning Ping")
                        }
                    }
                }
            }

            // 3. Evening Ping (default 10 PM)
            item(key = "evening_ping_card") {
                SettingsCard(title = "EVENING SUMMARY PING (DAYTIME METRICS ONLY)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Evening Activity & Vitals", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Steps, Calories, Distance, Workouts, Daytime HR, VO₂ Max, Floors — never last night's sleep",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.eveningPingEnabled,
                            onCheckedChange = onSetEveningPingEnabled
                        )
                    }

                    if (prefs.eveningPingEnabled) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        TimeSettingRow(
                            label = "Evening Ping Time",
                            value = formatMinutesAsClock(prefs.eveningPingMinutes),
                            onClick = { showTimePicker(prefs.eveningPingMinutes, onSetEveningPingTime) }
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = onTestEveningPing) {
                            Text("Send Test Evening Ping")
                        }
                    }
                }
            }

            // 4. Refresh, Persistence & Abnormality Sensitivity
            item(key = "sync_sensitivity_card") {
                SettingsCard(title = "REFRESH, PERSISTENCE & ABNORMALITIES") {
                    Text("Background Refresh Cadence", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60, 120).forEach { mins ->
                            FilterChip(
                                selected = prefs.refreshIntervalMinutes == mins,
                                onClick = { onSetRefreshInterval(mins) },
                                label = { Text(if (mins == 60) "1h" else if (mins == 120) "2h" else "${mins}m") }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("30-Day Baseline Drift Sensitivity", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SensitivityLevel.entries.forEach { level ->
                            FilterChip(
                                selected = prefs.sensitivity == level,
                                onClick = { onSetSensitivity(level) },
                                label = { Text(level.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onBackfillHistory) {
                        Text("Backfill Multi-Month History Now")
                    }
                }
            }

            // 5. Visible Metrics (App & Widget)
            item(key = "metrics_visibility_card") {
                SettingsCard(title = "CHOOSE METRICS (APP & FULL-PAGE WIDGET)") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Metric", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Text("App", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Widget", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    MetricType.entries.forEach { metric ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(metric.displayName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (metric.context == MetricContext.MORNING) "Morning" else "Evening",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = metric in prefs.dashboardMetrics,
                                    onCheckedChange = { onToggleDashboardMetric(metric, it) }
                                )
                                Checkbox(
                                    checked = metric in prefs.widgetMetrics,
                                    onCheckedChange = { onToggleWidgetMetric(metric, it) }
                                )
                            }
                        }
                    }
                }
            }

            // 6. Discovered Health Connect Sources
            item(key = "source_mapping_card") {
                SettingsCard(title = "HEALTH CONNECT SOURCE MAPPING") {
                    if (state.discoveredSources.isEmpty()) {
                        Text(
                            "No Health Connect source packages discovered yet. Run a sync after granting permissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.discoveredSources.forEach { src ->
                            val resolved = SourceClassifier.classify(src.packageName, prefs.sourceOverrides)
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = src.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val pillColor = when (resolved) {
                                        SourceBucket.SAMSUNG -> PrismColors.SamsungSapphire
                                        SourceBucket.GOOGLE -> PrismColors.GoogleEmerald
                                        SourceBucket.OTHER -> PrismColors.WarningAmber
                                    }
                                    StatusPill(text = resolved.fullLabel, color = pillColor)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = resolved == SourceBucket.SAMSUNG,
                                        onClick = { onSetSourceOverride(src.packageName, SourceBucket.SAMSUNG) },
                                        label = { Text("Samsung") }
                                    )
                                    FilterChip(
                                        selected = resolved == SourceBucket.GOOGLE,
                                        onClick = { onSetSourceOverride(src.packageName, SourceBucket.GOOGLE) },
                                        label = { Text("Google") }
                                    )
                                    FilterChip(
                                        selected = resolved == SourceBucket.OTHER,
                                        onClick = { onSetSourceOverride(src.packageName, SourceBucket.OTHER) },
                                        label = { Text("Ignore") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "settings_bottom") {
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun PermRow(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        StatusPill(
            text = value,
            color = if (ok) PrismColors.GoogleEmerald else PrismColors.WarningAmber
        )
    }
}

@Composable
private fun TimeSettingRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
