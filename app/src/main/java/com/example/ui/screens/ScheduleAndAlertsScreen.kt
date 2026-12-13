package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.BengaluruWasteSchedule
import com.example.domain.model.SchedulePreset
import com.example.domain.model.TrackerSettings
import com.example.domain.model.WindowCountdownState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.SystemReadinessState
import java.util.Locale

@Composable
fun ScheduleAndAlertsScreen(
    settings: TrackerSettings,
    countdown: WindowCountdownState,
    isCalibrating: Boolean,
    systemStatus: SystemReadinessState,
    onToggleAutoSchedule: (Boolean) -> Unit,
    onPickFromTime: () -> Unit,
    onPickToTime: () -> Unit,
    onApplyPreset: (SchedulePreset) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onSustainedSecondsChange: (Int) -> Unit,
    onCalibrateNoise: () -> Unit,
    onToggleWakeAlarmMode: (Boolean) -> Unit,
    onToggleSimulatorAudio: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onRequestExactAlarm: () -> Unit,
    onOpenBatteryGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("schedule_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Listening Schedule & Alerts",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Automatically start and stop morning listening using AlarmManager with WorkManager fallback.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1. Active From–To Timer Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Daily Auto-Schedule",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (settings.autoScheduleEnabled) {
                                        if (systemStatus.canScheduleExactAlarms) "Exact AlarmManager + WorkManager armed"
                                        else "WorkManager & inexact alarm fallback armed"
                                    } else {
                                        "Auto-scheduling paused"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = settings.autoScheduleEnabled,
                            onCheckedChange = onToggleAutoSchedule,
                            modifier = Modifier.testTag("auto_schedule_switch")
                        )
                    }

                    // Live Countdown Bar
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = countdown.statusHeadline,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = countdown.formattedCountdown,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { countdown.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                        }
                    }

                    // From & To Time Pickers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TimeWindowTile(
                            label = "FROM",
                            formattedTime = BengaluruWasteSchedule.formatMinutesOfDay(settings.windowStartMinutes),
                            onClick = onPickFromTime,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_from_time_tile")
                        )
                        TimeWindowTile(
                            label = "TO",
                            formattedTime = BengaluruWasteSchedule.formatMinutesOfDay(settings.windowEndMinutes),
                            onClick = onPickToTime,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_to_time_tile")
                        )
                    }

                    // Quick Presets
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Quick Presets",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val activePreset = settings.matchingPreset()
                            SchedulePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = activePreset == preset,
                                    onClick = { onApplyPreset(preset) },
                                    label = {
                                        Text(
                                            text = when (preset) {
                                                SchedulePreset.EARLY_MORNING -> "6:30–9:30"
                                                SchedulePreset.LATE_MORNING -> "9:00–11:30"
                                                SchedulePreset.ALL_DAY -> "All Day"
                                            },
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("preset_${preset.id}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Sensitivity, Calibration & Wake Alarm Mode Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Acoustic Detection & Alert Sound",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    // Room Noise Calibration Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Calibrated Room Noise Floor",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (settings.hasCalibratedNoise) {
                                    "Measured baseline: ${settings.noiseFloorDb.toInt()} dBFS"
                                } else {
                                    "Default: ${settings.noiseFloorDb.toInt()} dBFS (calibrate in quiet room)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = onCalibrateNoise,
                            enabled = !isCalibrating,
                            modifier = Modifier.testTag("schedule_calibrate_button")
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isCalibrating) "Sampling..." else "Calibrate 3s")
                        }
                    }

                    HorizontalDivider()

                    // Sensitivity Slider
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Alert Threshold",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${(settings.sensitivityThreshold * 100).toInt()}%",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Lower values detect distant trucks earlier; higher values reduce street false alarms.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = settings.sensitivityThreshold,
                            onValueChange = onSensitivityChange,
                            valueRange = 0.40f..0.90f
                        )
                    }

                    // Sustained Duration Selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Sustained Detection Lock (Anti-Horn Filter)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 3, 4, 5).forEach { sec ->
                                FilterChip(
                                    selected = settings.sustainedSecondsRequired == sec,
                                    onClick = { onSustainedSecondsChange(sec) },
                                    label = { Text("${sec}s+") },
                                    modifier = Modifier.testTag("sustained_${sec}s_chip")
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    // Wake / Alarm Mode Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Alarm,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = "Wake / Alarm Mode",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Use Alarm audio stream & DND-bypass channel so morning alerts ring even on silent mode.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.wakeAlarmModeEnabled,
                            onCheckedChange = onToggleWakeAlarmMode,
                            modifier = Modifier.testTag("wake_alarm_mode_switch")
                        )
                    }

                    // Simulator Audio Playback Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Play Audio in Simulate Mode",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Hear the synthesized approaching jingle out loud while testing detection.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.simulatorPlayAudio,
                            onCheckedChange = onToggleSimulatorAudio,
                            modifier = Modifier.testTag("simulator_audio_switch")
                        )
                    }
                }
            }
        }

        // 3. Permissions & Battery Guard Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Permissions & Reliability Guard",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    ReadinessRow(
                        icon = Icons.Rounded.Mic,
                        title = "Microphone Access",
                        subtitle = if (systemStatus.hasMicPermission) "Granted • Ready for offline DSP" else "Required for live listening",
                        isReady = systemStatus.hasMicPermission,
                        actionLabel = "Grant",
                        onAction = onRequestMicPermission
                    )
                    HorizontalDivider()
                    ReadinessRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Arrival Notifications",
                        subtitle = if (systemStatus.hasNotificationPermission) "Granted • High-priority alerts ready" else "Needed for truck arrival alerts",
                        isReady = systemStatus.hasNotificationPermission,
                        actionLabel = "Allow",
                        onAction = onRequestNotifPermission
                    )
                    HorizontalDivider()
                    ReadinessRow(
                        icon = Icons.Rounded.Alarm,
                        title = "Exact Morning Alarms",
                        subtitle = if (systemStatus.canScheduleExactAlarms) "Exact AlarmManager active" else "Using WorkManager fallback (tap for exact)",
                        isReady = systemStatus.canScheduleExactAlarms,
                        actionLabel = "Enable",
                        onAction = onRequestExactAlarm
                    )
                    HorizontalDivider()
                    ReadinessRow(
                        icon = if (systemStatus.isIgnoringBatteryOptimizations) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryAlert,
                        title = "Battery Optimization",
                        subtitle = if (systemStatus.isIgnoringBatteryOptimizations) "Unrestricted • Safe during sleep" else "Optimized • Tap for setup guide",
                        isReady = systemStatus.isIgnoringBatteryOptimizations,
                        actionLabel = "Guide",
                        onAction = onOpenBatteryGuide
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun TimeWindowTile(
    label: String,
    formattedTime: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formattedTime,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Tap to change",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ReadinessRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isReady) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "$title ready",
                tint = MaterialTheme.colorScheme.primary
            )
        } else {
            Button(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}
