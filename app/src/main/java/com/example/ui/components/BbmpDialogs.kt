package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.JingleRecordingProgress
import com.example.domain.model.BengaluruWasteSchedule
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale

enum class RationaleDialogType {
    MICROPHONE,
    NOTIFICATIONS,
    EXACT_ALARM
}

@Composable
fun PermissionRationaleDialog(
    type: RationaleDialogType,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val (icon, title, body, buttonText) = when (type) {
        RationaleDialogType.MICROPHONE -> Quadruple(
            Icons.Rounded.Mic,
            "Microphone Access Required",
            "Namma BBMP Truck Tracker analyzes audio strictly offline on your device to recognize the BBMP loudspeaker jingle (300–3,400 Hz). No audio is ever uploaded.",
            "Allow Microphone"
        )
        RationaleDialogType.NOTIFICATIONS -> Quadruple(
            Icons.Rounded.NotificationsActive,
            "Enable Arrival Alerts",
            "Notifications let us alert you immediately with sound and vibration when the BBMP garbage collection truck approaches your gate — even if your screen is off.",
            "Allow Notifications"
        )
        RationaleDialogType.EXACT_ALARM -> Quadruple(
            Icons.Rounded.Alarm,
            "Exact Morning Alarm Access",
            "Allowing Exact Alarms starts your listening window right on time (e.g., 6:30 AM) even in Doze mode. Without it, the app still runs using WorkManager fallback.",
            "Open Alarm Settings"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        },
        title = { Text(text = title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(text = body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("rationale_confirm_button")
            ) {
                Text(buttonText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Not Now")
            }
        }
    )
}

@Composable
fun BatteryOptimizationGuideDialog(
    isUnrestricted: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isUnrestricted) Icons.Rounded.CheckCircle else Icons.Rounded.BatteryAlert,
                contentDescription = null,
                tint = if (isUnrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = if (isUnrestricted) "Battery Mode: Unrestricted" else "Keep Morning Radar Alive",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isUnrestricted) {
                        "Great! Android will not suspend Namma BBMP Truck Tracker during your morning listening window."
                    } else {
                        "Android battery savers can pause background microphone services while your phone screen is locked."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Recommended Steps:",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "1. Tap \"Open Battery Settings\" below.\n" +
                                "2. Find Namma BBMP Truck Tracker.\n" +
                                "3. Select \"Unrestricted\" or \"Don't optimize\".\n" +
                                "4. On Xiaomi/OnePlus/Samsung, also enable Auto-Start if available.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_battery_settings_button")
            ) {
                Text("Open Battery Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowTimePickerDialog(
    title: String,
    initialMinutesOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val clampedInitial = ((initialMinutesOfDay % 1440) + 1440) % 1440
    val initHour = (clampedInitial / 60).coerceIn(0, 23)
    val initMinute = (clampedInitial % 60).coerceIn(0, 59)

    val state = rememberTimePickerState(
        initialHour = initHour,
        initialMinute = initMinute,
        is24Hour = false
    )

    // Keep an explicit AM/PM toggle synced with TimePickerState so AM/PM is never clipped
    // and 12:xx AM / 12:xx PM always resolves deterministically without a 12-hour offset.
    var isPm by remember { mutableStateOf(initHour >= 12) }
    LaunchedEffect(state.isAfternoon) {
        isPm = state.isAfternoon
    }

    val resolvedMinutes = BengaluruWasteSchedule.resolveMinutesOfDay(
        pickerHour = state.hour,
        pickerMinute = state.minute,
        isAfternoon = isPm,
        is24Hour = false
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = BengaluruWasteSchedule.formatMinutesOfDay(resolvedMinutes),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("time_picker_preview_text")
                        )
                    }
                }

                // Clear, always-visible AM / PM selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = !isPm,
                        onClick = {
                            isPm = false
                            state.isAfternoon = false
                        },
                        label = {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("AM (Morning)", fontWeight = FontWeight.SemiBold)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("time_picker_am_chip")
                    )
                    FilterChip(
                        selected = isPm,
                        onClick = {
                            isPm = true
                            state.isAfternoon = true
                        },
                        label = {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("PM (Afternoon/Night)", fontWeight = FontWeight.SemiBold)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("time_picker_pm_chip")
                    )
                }

                TimePicker(state = state)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(resolvedMinutes) },
                        modifier = Modifier.testTag("time_picker_confirm")
                    ) {
                        Text("Set Time")
                    }
                }
            }
        }
    }
}

@Composable
fun RecordCustomJingleDialog(
    recordingProgress: JingleRecordingProgress,
    onStartRecording: (name: String, durationSeconds: Int) -> Unit,
    onStopEarly: () -> Unit,
    onDismiss: () -> Unit
) {
    var jingleName by remember { mutableStateOf("My Street BBMP Song") }
    var selectedDuration by remember { mutableIntStateOf(8) }
    val primaryColor = MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = {
            if (!recordingProgress.isRecording) onDismiss()
        },
        title = {
            Text(
                text = if (recordingProgress.isRecording) "Recording Street Jingle..." else "Record Custom BBMP Jingle",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Hold your phone near a window or gate while your street's BBMP truck plays its song. We extract a compact offline MFCC fingerprint.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = jingleName,
                    onValueChange = { jingleName = it },
                    label = { Text("Jingle Name") },
                    singleLine = true,
                    enabled = !recordingProgress.isRecording,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jingle_name_input")
                )

                if (!recordingProgress.isRecording) {
                    Text(
                        text = "Sample Length",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 8, 10).forEach { sec ->
                            FilterChip(
                                selected = selectedDuration == sec,
                                onClick = { selectedDuration = sec },
                                label = { Text("${sec}s") }
                            )
                        }
                    }
                } else {
                    // Live recording level visualizer
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            val bars = recordingProgress.waveform
                            val count = bars.size.coerceAtLeast(1)
                            val slotW = size.width / count
                            val barW = (slotW * 0.62f).coerceAtLeast(2f)
                            for (i in 0 until count) {
                                val amp = kotlin.math.abs(bars[i]).coerceIn(0.08f, 1f)
                                val h = amp * size.height
                                drawRoundRect(
                                    color = primaryColor,
                                    topLeft = Offset(i * slotW, (size.height - h) / 2f),
                                    size = Size(barW, h),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Capturing 16 kHz MFCC...",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1fs / %.0fs",
                                recordingProgress.elapsedMs / 1000f,
                                recordingProgress.targetMs / 1000f
                            ),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    LinearProgressIndicator(
                        progress = { recordingProgress.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                }
            }
        },
        confirmButton = {
            if (recordingProgress.isRecording) {
                Button(
                    onClick = onStopEarly,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("stop_save_recording_button")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Stop & Save")
                }
            } else {
                Button(
                    onClick = { onStartRecording(jingleName.trim(), selectedDuration) },
                    modifier = Modifier.testTag("start_record_jingle_button")
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Start Recording")
                }
            }
        },
        dismissButton = {
            if (!recordingProgress.isRecording) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
