package com.vinesh.healthprism.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vinesh.healthprism.R
import com.vinesh.healthprism.domain.model.MetricContext
import com.vinesh.healthprism.domain.model.TimeRange
import com.vinesh.healthprism.ui.theme.PrismColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onSelectRange: (TimeRange) -> Unit,
    onStepDate: (Int) -> Unit,
    onJumpToday: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onClearToast: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearToast()
        }
    }

    val morningCards = remember(state.cards) {
        state.cards.filter { it.metricType.context == MetricContext.MORNING }
    }
    val eveningCards = remember(state.cards) {
        state.cards.filter { it.metricType.context == MetricContext.EVENING }
    }

    val lastSyncText = remember(state.latestSync) {
        state.latestSync?.let { log ->
            val fmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
            Instant.ofEpochMilli(log.timestampMs).atZone(ZoneId.systemDefault()).format(fmt)
        } ?: "—"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Brand Bar
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "HealthPrism",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.width(10.dp))
                            SourceLegendDots()
                        }
                        Text(
                            text = "Synced $lastSyncText · Hourly Health Connect",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(20.dp),
                                strokeWidth = 2.dp,
                                color = PrismColors.SamsungSapphire
                            )
                        } else {
                            IconButton(onClick = onRefresh) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh now",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }

                        Box {
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Settings",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            if (state.unmappedSourceCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 8.dp, end = 8.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(PrismColors.WarningAmber)
                                )
                            }
                        }
                    }
                }
            }

            // Day / Week / Month Segmented Switcher + Date Stepper
            item(key = "range_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RangeSegmentedBar(
                        selected = state.timeRange,
                        onSelect = onSelectRange
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { onStepDate(-1) }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = state.rangeLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (!state.isToday) {
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    text = "Today",
                                    color = PrismColors.SamsungSapphire,
                                    modifier = Modifier.clickable(onClick = onJumpToday)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onStepDate(1) },
                            enabled = !state.isToday
                        ) {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = "Next",
                                tint = if (state.isToday) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                }
                            )
                        }
                    }
                }
            }

            // Permissions & Setup Banner if incomplete
            if (!state.permissionStatus.allCoreGranted || !state.permissionStatus.batteryUnrestricted) {
                item(key = "setup_card") {
                    SetupBannerCard(
                        status = state.permissionStatus,
                        onRequestPermissions = onRequestPermissions,
                        onOpenBatterySettings = onOpenBatterySettings
                    )
                }
            }

            // Pinned Abnormalities Banner
            if (state.anomalies.isNotEmpty()) {
                item(key = "anomalies") {
                    AbnormalitiesBanner(anomalies = state.anomalies)
                }
            }

            // Section 1: Overnight Recovery
            if (morningCards.isNotEmpty()) {
                item(key = "section_morning") {
                    SectionHeader(
                        title = "OVERNIGHT RECOVERY",
                        subtitle = "Morning wake-up ping metrics"
                    )
                }
                items(morningCards, key = { "m_${it.metricType.name}" }) { card ->
                    ComparisonMetricCard(card = card, range = state.timeRange)
                }
            }

            // Section 2: Daytime Activity & Vitals
            if (eveningCards.isNotEmpty()) {
                item(key = "section_evening") {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader(
                        title = "DAYTIME ACTIVITY & VITALS",
                        subtitle = "Evening summary ping metrics"
                    )
                }
                items(eveningCards, key = { "e_${it.metricType.name}" }) { card ->
                    ComparisonMetricCard(card = card, range = state.timeRange)
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SourceLegendDots() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.ic_source_samsung),
                contentDescription = "Samsung",
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text("Sam", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.ic_source_google),
                contentDescription = "Google",
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text("Goo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RangeSegmentedBar(
    selected: TimeRange,
    onSelect: (TimeRange) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TimeRange.entries.forEach { range ->
                val isSelected = range == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surface
                        )
                        .clickable { onSelect(range) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = range.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SetupBannerCard(
    status: PermissionStatus,
    onRequestPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, PrismColors.SamsungSapphire.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (!status.hasAnyMetrics) "Connect Health Connect" else "Finish Background Setup",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Permissions: ${status.grantedMetricCount}/${status.totalMetricCount} metrics" +
                    " · Background ${if (status.backgroundGranted) "OK" else "Needed"}" +
                    " · History ${if (status.historyGranted) "OK" else "30d only"}" +
                    " · Battery ${if (status.batteryUnrestricted) "Unrestricted" else "Restricted"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!status.allCoreGranted) {
                    Button(
                        onClick = onRequestPermissions,
                        colors = ButtonDefaults.buttonColors(containerColor = PrismColors.SamsungSapphire)
                    ) {
                        Text("Grant Health Connect", color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                if (!status.batteryUnrestricted) {
                    OutlinedButton(onClick = onOpenBatterySettings) {
                        Text("Unrestrict Battery")
                    }
                }
            }
        }
    }
}
