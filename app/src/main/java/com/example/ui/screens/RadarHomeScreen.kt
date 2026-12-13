package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Recycling
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.PickupEventEntity
import com.example.domain.model.AudioAnalysisSnapshot
import com.example.domain.model.BengaluruWasteSchedule
import com.example.domain.model.DetectionMode
import com.example.domain.model.TodayWasteGuidance
import com.example.domain.model.TrackerSettings
import com.example.domain.model.WindowCountdownState
import com.example.ui.components.AcousticRadarCard
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.DryWasteBlue
import com.example.ui.theme.DryWasteContainer
import com.example.ui.theme.DryWasteOnContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MarigoldBright
import com.example.ui.theme.RadarNeonMint
import com.example.ui.viewmodel.SystemReadinessState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RadarHomeScreen(
    settings: TrackerSettings,
    audioState: AudioAnalysisSnapshot,
    countdown: WindowCountdownState,
    todayGuidance: TodayWasteGuidance,
    todayHandover: PickupEventEntity?,
    systemStatus: SystemReadinessState,
    onToggleListening: () -> Unit,
    onToggleSimulation: () -> Unit,
    onCalibrateNoise: () -> Unit,
    onSelectMode: (DetectionMode) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onMarkCollected: () -> Unit,
    onSwapWasteDay: () -> Unit,
    onDismissAlert: () -> Unit,
    onOpenScheduleTab: () -> Unit,
    onOpenBatteryGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("radar_home_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. High-Priority Arrival Alert Banner (animates in when truck detected)
        item(key = "arrival_alert_banner") {
            AnimatedVisibility(
                visible = audioState.alertActive,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                TruckArrivalAlertBanner(
                    audioState = audioState,
                    onMarkCollected = onMarkCollected,
                    onDismiss = onDismissAlert
                )
            }
        }

        // 2. Hero Bengaluru Morning Banner & Primary Action Controls
        item(key = "hero_banner") {
            HeroControlCard(
                audioState = audioState,
                settings = settings,
                onToggleListening = onToggleListening,
                onToggleSimulation = onToggleSimulation
            )
        }

        // 3. Error / Battery Advisory Strip if needed
        if (audioState.errorMessage != null) {
            item(key = "error_strip") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = audioState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // 4. Live Active From–To Countdown Timer Card
        item(key = "countdown_card") {
            ActiveWindowCountdownCard(
                settings = settings,
                countdown = countdown,
                onClickEdit = onOpenScheduleTab
            )
        }

        // 5. Live Acoustic Radar Spectrum & Proximity Scope
        item(key = "acoustic_radar") {
            AcousticRadarCard(
                audioState = audioState,
                settings = settings
            )
        }

        // 6. Quick Detection Controls (Mode Switch + 3s Calibrate + Sensitivity Slider)
        item(key = "quick_dsp_controls") {
            QuickDspControlsCard(
                settings = settings,
                isCalibrating = audioState.isCalibrating,
                onSelectMode = onSelectMode,
                onCalibrateNoise = onCalibrateNoise,
                onSensitivityChange = onSensitivityChange
            )
        }

        // 7. Today's Bengaluru BBMP Waste Segregation & Handover Card
        item(key = "today_waste_card") {
            TodayBengaluruWasteCard(
                guidance = todayGuidance,
                todayHandover = todayHandover,
                onMarkCollected = onMarkCollected,
                onSwapWasteDay = onSwapWasteDay
            )
        }

        // 8. Battery Reliability Hint (only shown if Android battery optimization is still restricting)
        if (!systemStatus.isIgnoringBatteryOptimizations) {
            item(key = "battery_hint") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenBatteryGuide)
                        .testTag("battery_hint_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = "Battery optimization advice",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Keep Morning Service Reliable",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Tap to set battery mode to Unrestricted so Android won't pause morning listening.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun TruckArrivalAlertBanner(
    audioState: AudioAnalysisSnapshot,
    onMarkCollected: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("truck_arrival_alert_banner"),
        shape = RoundedCornerShape(22.dp),
        color = AlertCrimson,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFFB71C1C), Color(0xFFD84315))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalShipping,
                            contentDescription = "BBMP truck detected",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "BBMP TRUCK NEARBY!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "${audioState.proximity.displayTitle} • ${audioState.confidencePercent}% match",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dismiss_alert_icon_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss arrival alert",
                        tint = Color.White
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onMarkCollected,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = EmeraldPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("banner_mark_collected_button")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Mark Collected", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
                    modifier = Modifier.testTag("banner_dismiss_button")
                ) {
                    Text("Dismiss")
                }
            }
        }
    }
}

@Composable
private fun HeroControlCard(
    audioState: AudioAnalysisSnapshot,
    settings: TrackerSettings,
    onToggleListening: () -> Unit,
    onToggleSimulation: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_bengaluru_truck_hero_1796764301435),
                contentDescription = "Bengaluru morning lane with approaching BBMP truck",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(215.dp)
            )

            // Rich readable gradient scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(215.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0A2217).copy(alpha = 0.55f),
                                Color(0xFF0A2217).copy(alpha = 0.35f),
                                Color(0xFF0A2217).copy(alpha = 0.88f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(215.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Civic Badge Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = Color(0xFF0A2217).copy(alpha = 0.72f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            audioState.isSimulating -> MarigoldBright
                                            audioState.isListening -> RadarNeonMint
                                            else -> Color.White.copy(alpha = 0.5f)
                                        }
                                    )
                            )
                            Text(
                                text = when {
                                    audioState.isSimulating -> "SIMULATING TRUCK"
                                    audioState.isListening -> "LIVE LISTENING"
                                    else -> "OFFLINE RADAR READY"
                                },
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MarigoldBright.copy(alpha = 0.92f)
                    ) {
                        Text(
                            text = settings.detectionMode.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF2B1700),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Bottom Title + Dual Primary Controls
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Text(
                            text = "Namma BBMP Truck Tracker",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "100% on-device Bengaluru PA jingle detector",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val isLiveMic = audioState.isListening && !audioState.isSimulating
                        Button(
                            onClick = onToggleListening,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isLiveMic) AlertCrimson else EmeraldPrimary,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("toggle_listening_button")
                        ) {
                            Icon(
                                imageVector = if (isLiveMic) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isLiveMic) "Stop Listening" else "Listen Now",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FilledTonalButton(
                            onClick = onToggleSimulation,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (audioState.isSimulating) MarigoldBright else Color.White.copy(alpha = 0.22f),
                                contentColor = if (audioState.isSimulating) Color(0xFF281600) else Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("simulate_truck_button")
                        ) {
                            Icon(
                                imageVector = if (audioState.isSimulating) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (audioState.isSimulating) "Stop Sim" else "Simulate Truck",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveWindowCountdownCard(
    settings: TrackerSettings,
    countdown: WindowCountdownState,
    onClickEdit: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClickEdit)
            .testTag("active_window_countdown_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = "Active window schedule",
                        tint = if (countdown.isInsideWindow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                    Column {
                        Text(
                            text = countdown.statusHeadline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = countdown.statusSubtext,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = countdown.formattedCountdown,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = if (countdown.isInsideWindow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("countdown_clock_text")
                    )
                    Text(
                        text = if (settings.autoScheduleEnabled) "Auto-Armed" else "Manual Only",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.autoScheduleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { countdown.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = if (countdown.isInsideWindow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "From ${BengaluruWasteSchedule.formatMinutesOfDay(settings.windowStartMinutes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "To ${BengaluruWasteSchedule.formatMinutesOfDay(settings.windowEndMinutes)} • Tap to edit",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun QuickDspControlsCard(
    settings: TrackerSettings,
    isCalibrating: Boolean,
    onSelectMode: (DetectionMode) -> Unit,
    onCalibrateNoise: () -> Unit,
    onSensitivityChange: (Float) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Detector Tuning",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                FilledTonalButton(
                    onClick = onCalibrateNoise,
                    enabled = !isCalibrating,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("calibrate_room_noise_button")
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isCalibrating) "Calibrating..." else "Calibrate Noise (3s)",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            // Mode Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetectionMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.detectionMode == mode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode.shortLabel) },
                        leadingIcon = if (settings.detectionMode == mode) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_chip_${mode.name.lowercase(Locale.US)}")
                    )
                }
            }

            // Sensitivity Threshold Slider
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Alert Threshold",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "${(settings.sensitivityThreshold * 100).toInt()}% • Floor ${settings.noiseFloorDb.toInt()} dB",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = settings.sensitivityThreshold,
                    onValueChange = onSensitivityChange,
                    valueRange = 0.40f..0.90f,
                    modifier = Modifier.testTag("sensitivity_slider")
                )
            }
        }
    }
}

@Composable
private fun TodayBengaluruWasteCard(
    guidance: TodayWasteGuidance,
    todayHandover: PickupEventEntity?,
    onMarkCollected: () -> Unit,
    onSwapWasteDay: () -> Unit
) {
    val timeFormatter = SimpleDateFormat("hh:mm a", Locale.US)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_waste_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Today • ${guidance.dayOfWeekName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = guidance.tomorrowWasteLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = if (guidance.isDryWasteDay) DryWasteContainer else EmeraldContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (guidance.isDryWasteDay) Icons.Rounded.Recycling else Icons.Rounded.Eco,
                                contentDescription = null,
                                tint = if (guidance.isDryWasteDay) DryWasteBlue else EmeraldPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (guidance.isDryWasteDay) "DRY WASTE" else "WET WASTE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (guidance.isDryWasteDay) DryWasteOnContainer else EmeraldOnContainer
                            )
                        }
                    }

                    IconButton(
                        onClick = onSwapWasteDay,
                        modifier = Modifier.testTag("swap_waste_day_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Swap Wet and Dry waste day",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Alternating 2-Bin Summary Row (Wet & Dry Only)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WasteBinPill(
                    title = "Wet Waste",
                    subtitle = if (!guidance.isDryWasteDay) "TODAY!" else "Tomorrow",
                    bg = if (!guidance.isDryWasteDay) EmeraldPrimary else EmeraldContainer.copy(alpha = 0.55f),
                    fg = if (!guidance.isDryWasteDay) Color.White else EmeraldOnContainer,
                    emphasized = !guidance.isDryWasteDay,
                    modifier = Modifier.weight(1f)
                )
                WasteBinPill(
                    title = "Dry Waste",
                    subtitle = if (guidance.isDryWasteDay) "TODAY!" else "Tomorrow",
                    bg = if (guidance.isDryWasteDay) DryWasteBlue else DryWasteContainer.copy(alpha = 0.55f),
                    fg = if (guidance.isDryWasteDay) Color.White else DryWasteOnContainer,
                    emphasized = guidance.isDryWasteDay,
                    modifier = Modifier.weight(1f)
                )
            }

            // Today Handover Status Bar
            if (todayHandover != null) {
                val timeText = todayHandover.handedOverAtMs?.let { timeFormatter.format(Date(it)) } ?: "Today"
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmeraldContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Handed over today",
                            tint = EmeraldPrimary
                        )
                        Column {
                            Text(
                                text = "Waste Handed Over Today",
                                style = MaterialTheme.typography.titleSmall,
                                color = EmeraldOnContainer
                            )
                            Text(
                                text = "Logged at $timeText • ${todayHandover.wasteTypesSummary}",
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldOnContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = "Not handed over yet today",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = onMarkCollected,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("home_mark_collected_button")
                    ) {
                        Text("Mark Collected")
                    }
                }
            }
        }
    }
}

@Composable
private fun WasteBinPill(
    title: String,
    subtitle: String,
    bg: Color,
    fg: Color,
    emphasized: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = fg
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = fg.copy(alpha = if (emphasized) 0.95f else 0.72f)
        )
    }
}
