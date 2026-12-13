package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.AudioAnalysisSnapshot
import com.example.domain.model.TrackerSettings
import com.example.domain.model.TruckProximity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RadarAmberGlow
import com.example.ui.theme.RadarCrimsonGlow
import com.example.ui.theme.RadarNeonMint
import com.example.ui.theme.RadarSlateBg
import com.example.ui.theme.RadarSlateElevated
import com.example.ui.theme.RadarSlateSurface
import com.example.ui.theme.RadarTextMuted
import com.example.ui.theme.RadarTextPrimary
import java.util.Locale

/**
 * High-contrast dark-slate acoustic radar instrument showing:
 * - Real-time 32-band FFT spectrum highlighting the 300–3,400 Hz PA horn band
 * - Calibrated ambient noise floor overlay line
 * - Live PCM waveform ribbon
 * - Estimated proximity stage (Quiet -> Distant -> Approaching -> At Your Gate)
 * - Match confidence %, PA-band dB / SNR, and sustained lock bar
 */
@Composable
fun AcousticRadarCard(
    audioState: AudioAnalysisSnapshot,
    settings: TrackerSettings,
    modifier: Modifier = Modifier
) {
    val proximityAccent by animateColorAsState(
        targetValue = when (audioState.proximity) {
            TruckProximity.QUIET -> RadarNeonMint
            TruckProximity.DISTANT -> RadarNeonMint
            TruckProximity.APPROACHING -> RadarAmberGlow
            TruckProximity.AT_YOUR_GATE -> RadarCrimsonGlow
        },
        label = "proximity_accent"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "radar_pulse")
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_radius"
    )

    val animatedSustained by animateFloatAsState(
        targetValue = audioState.sustainedProgress,
        animationSpec = spring(),
        label = "sustained_progress"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("acoustic_radar_card"),
        shape = RoundedCornerShape(24.dp),
        color = RadarSlateBg,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(RadarSlateSurface, RadarSlateBg)
                    )
                )
                .border(
                    width = 1.dp,
                    color = proximityAccent.copy(alpha = if (audioState.isListening) 0.42f else 0.16f),
                    shape = RoundedCornerShape(24.dp)
                )
                .padding(18.dp)
        ) {
            // Top Status & Proximity Header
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
                        modifier = Modifier.size(38.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (audioState.isListening || audioState.isCalibrating) {
                            Canvas(modifier = Modifier.size(38.dp)) {
                                drawCircle(
                                    color = proximityAccent.copy(alpha = (1.35f - pulseRadius).coerceIn(0f, 0.45f)),
                                    radius = size.minDimension * 0.36f * pulseRadius
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(proximityAccent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when {
                                    audioState.proximity.level >= 2 -> Icons.Rounded.LocalShipping
                                    audioState.isListening -> Icons.Rounded.Sensors
                                    else -> Icons.Rounded.Hearing
                                },
                                contentDescription = "Acoustic radar status",
                                tint = proximityAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = when {
                                audioState.isCalibrating -> "Calibrating Room Floor..."
                                audioState.isSimulating -> "SIMULATION • ${audioState.proximity.displayTitle.uppercase(Locale.US)}"
                                audioState.isListening -> audioState.proximity.displayTitle
                                else -> "Radar Standby"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = RadarTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                audioState.isSimulating && audioState.simulatorPhaseText.isNotBlank() ->
                                    audioState.simulatorPhaseText
                                else -> audioState.matchedLabel
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = RadarTextMuted,
                            maxLines = 1
                        )
                    }
                }

                // Live Match Confidence Pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(proximityAccent.copy(alpha = 0.16f))
                        .border(1.dp, proximityAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("confidence_badge")
                ) {
                    Text(
                        text = "${audioState.confidencePercent}%",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = proximityAccent
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 32-Band Real-time FFT Spectrum Analyzer (300–3,400 Hz PA band highlighted)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF09110D))
                    .border(1.dp, Color(0xFF1F362B), RoundedCornerShape(16.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                SpectrumAndWaveformCanvas(
                    spectrumBands = audioState.spectrumBands,
                    waveformSamples = audioState.waveformSamples,
                    noiseFloorDb = settings.noiseFloorDb,
                    isActive = audioState.isListening || audioState.isCalibrating,
                    accentColor = proximityAccent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(98.dp)
                )

                // Subtle PA Band frequency markers
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "100 Hz",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        color = RadarTextMuted.copy(alpha = 0.65f)
                    )
                    Text(
                        text = "PA HORN BAND: 300–3,400 Hz",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        color = RadarNeonMint.copy(alpha = 0.85f),
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "4.8 kHz",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        color = RadarTextMuted.copy(alpha = 0.65f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Proximity Stage Indicator (Distant -> Approaching -> At Your Gate)
            ProximityStageBar(
                proximity = audioState.proximity,
                activeColor = proximityAccent
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Sustained Detection Lock Bar (prevents horn/doorbell false positives)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = RadarTextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (audioState.isCalibrating) "Room Floor Calibration" else "Sustained Lock (Anti-False-Alert)",
                        style = MaterialTheme.typography.labelMedium,
                        color = RadarTextMuted
                    )
                }
                Text(
                    text = if (audioState.isCalibrating) {
                        "${(audioState.calibrationProgress * 100).toInt()}%"
                    } else {
                        String.format(
                            Locale.US,
                            "%.1fs / %ds",
                            audioState.sustainedSeconds,
                            audioState.sustainedTargetSeconds
                        )
                    },
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (audioState.sustainedSeconds > 0.2f || audioState.isCalibrating) proximityAccent else RadarTextMuted
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            LinearProgressIndicator(
                progress = { if (audioState.isCalibrating) audioState.calibrationProgress else animatedSustained },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = proximityAccent,
                trackColor = RadarSlateElevated
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Crisp Telemetry Readout Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryMetricTile(
                    label = "PA BAND",
                    value = String.format(Locale.US, "%.0f dB", audioState.paBandDb),
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricTile(
                    label = "ABOVE FLOOR",
                    value = String.format(Locale.US, "%+.0f dB", audioState.snrDb),
                    highlightColor = if (audioState.snrDb >= 10f) proximityAccent else RadarTextPrimary,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricTile(
                    label = "THRESHOLD",
                    value = "${(settings.sensitivityThreshold * 100).toInt()}%",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SpectrumAndWaveformCanvas(
    spectrumBands: List<Float>,
    waveformSamples: List<Float>,
    noiseFloorDb: Float,
    isActive: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val spectrumTop = 16f
        val spectrumBottom = h * 0.72f
        val spectrumHeight = (spectrumBottom - spectrumTop).coerceAtLeast(10f)

        // Highlight 300–3,400 Hz PA band region (approx bars 8..27 out of 32 log-spaced bars)
        val paStartX = w * (8f / 32f)
        val paEndX = w * (27f / 32f)
        drawRect(
            color = RadarNeonMint.copy(alpha = 0.06f),
            topLeft = Offset(paStartX, spectrumTop),
            size = Size(paEndX - paStartX, spectrumHeight)
        )

        // Draw calibrated room noise floor dashed reference line
        val floorNorm = ((noiseFloorDb + 75f) / 62f).coerceIn(0.08f, 0.85f)
        val floorY = spectrumBottom - (floorNorm * spectrumHeight)
        drawLine(
            color = RadarAmberGlow.copy(alpha = 0.45f),
            start = Offset(0f, floorY),
            end = Offset(w, floorY),
            strokeWidth = 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
        )

        // Draw 32 FFT spectrum bars
        val barCount = spectrumBands.size.coerceAtLeast(1)
        val slotW = w / barCount
        val barW = (slotW * 0.66f).coerceAtLeast(2f)

        for (i in 0 until barCount) {
            val mag = if (isActive) spectrumBands[i].coerceIn(0.04f, 1f) else 0.05f
            val inPaBand = i in 8..27
            val barH = mag * spectrumHeight
            val left = i * slotW + (slotW - barW) / 2f
            val top = spectrumBottom - barH

            val barColor = when {
                !isActive -> Color(0xFF284336)
                inPaBand && mag > 0.65f -> accentColor
                inPaBand -> RadarNeonMint.copy(alpha = 0.85f)
                else -> Color(0xFF4A6B5C)
            }

            drawRoundRect(
                color = barColor,
                topLeft = Offset(left, top),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }

        // Draw live PCM waveform ribbon along bottom strip
        val waveCenterY = h * 0.88f
        val waveAmp = h * 0.11f
        val waveCount = waveformSamples.size
        if (waveCount > 1) {
            val path = Path()
            val stepX = w / (waveCount - 1)
            for (i in 0 until waveCount) {
                val sample = if (isActive) waveformSamples[i] else 0f
                val x = i * stepX
                val y = waveCenterY - sample * waveAmp
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = accentColor.copy(alpha = if (isActive) 0.85f else 0.25f),
                style = Stroke(width = 2.2f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun ProximityStageBar(
    proximity: TruckProximity,
    activeColor: Color
) {
    val stages = listOf(
        TruckProximity.DISTANT to "Distant",
        TruckProximity.APPROACHING to "Approaching",
        TruckProximity.AT_YOUR_GATE to "At Your Gate"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        stages.forEach { (stage, title) ->
            val reached = proximity.level >= stage.level
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (reached) activeColor.copy(alpha = 0.20f) else RadarSlateElevated.copy(alpha = 0.55f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (reached) activeColor.copy(alpha = 0.65f) else Color.Transparent,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (reached) FontWeight.Bold else FontWeight.Medium,
                    color = if (reached) activeColor else RadarTextMuted.copy(alpha = 0.65f)
                )
            }
        }
    }
}

@Composable
private fun TelemetryMetricTile(
    label: String,
    value: String,
    highlightColor: Color = RadarTextPrimary,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(RadarSlateElevated.copy(alpha = 0.65f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.5.sp,
            color = RadarTextMuted
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = highlightColor
        )
    }
}
