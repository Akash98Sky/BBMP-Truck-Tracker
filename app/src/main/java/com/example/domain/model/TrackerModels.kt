package com.example.domain.model

enum class DetectionMode(val label: String, val shortLabel: String) {
    SPECTRAL_PA(
        label = "Spectral & Cadence PA",
        shortLabel = "Spectral PA"
    ),
    CUSTOM_JINGLE(
        label = "Custom Jingle Match",
        shortLabel = "Custom Jingle"
    );

    companion object {
        fun fromName(name: String?): DetectionMode =
            entries.firstOrNull { it.name == name } ?: SPECTRAL_PA
    }
}

enum class TruckProximity(
    val displayTitle: String,
    val subtitle: String,
    val level: Int
) {
    QUIET(
        displayTitle = "Quiet Street",
        subtitle = "No BBMP loudspeaker detected",
        level = 0
    ),
    DISTANT(
        displayTitle = "Distant",
        subtitle = "Faint PA melody 2–3 lanes away",
        level = 1
    ),
    APPROACHING(
        displayTitle = "Approaching",
        subtitle = "Signal rising — prepare your bins",
        level = 2
    ),
    AT_YOUR_GATE(
        displayTitle = "At Your Gate",
        subtitle = "Loud PA signal right outside!",
        level = 3
    )
}

enum class SchedulePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val startMinutes: Int,
    val endMinutes: Int
) {
    EARLY_MORNING(
        id = "early_morning",
        label = "6:30 – 9:30 AM",
        subtitle = "Standard BBMP morning",
        startMinutes = 6 * 60 + 30,
        endMinutes = 9 * 60 + 30
    ),
    LATE_MORNING(
        id = "late_morning",
        label = "9:00 – 11:30 AM",
        subtitle = "Late street route",
        startMinutes = 9 * 60,
        endMinutes = 11 * 60 + 30
    ),
    ALL_DAY(
        id = "all_day",
        label = "All Day",
        subtitle = "24-hour continuous",
        startMinutes = 0,
        endMinutes = 23 * 60 + 59
    )
}

data class TrackerSettings(
    val windowStartMinutes: Int = 6 * 60 + 30, // 06:30 AM
    val windowEndMinutes: Int = 9 * 60 + 30,   // 09:30 AM
    val autoScheduleEnabled: Boolean = true,
    val detectionMode: DetectionMode = DetectionMode.SPECTRAL_PA,
    val activeJingleId: Long? = null,
    val noiseFloorDb: Float = -54f,
    val hasCalibratedNoise: Boolean = false,
    val sensitivityThreshold: Float = 0.62f,   // 0.40f..0.90f
    val sustainedSecondsRequired: Int = 3,     // 3..6 seconds
    val wakeAlarmModeEnabled: Boolean = false,
    val simulatorPlayAudio: Boolean = true,
    val swapAlternateWasteDay: Boolean = false
) {
    val isAllDay: Boolean
        get() = windowStartMinutes == 0 && windowEndMinutes >= 23 * 60 + 59

    fun matchingPreset(): SchedulePreset? =
        SchedulePreset.entries.firstOrNull {
            it.startMinutes == windowStartMinutes && it.endMinutes == windowEndMinutes
        }
}

data class WindowCountdownState(
    val isInsideWindow: Boolean,
    val progress: Float,
    val formattedCountdown: String,
    val statusHeadline: String,
    val statusSubtext: String,
    val secondsRemaining: Long
)

data class AudioAnalysisSnapshot(
    val isListening: Boolean = false,
    val isSimulating: Boolean = false,
    val isCalibrating: Boolean = false,
    val calibrationProgress: Float = 0f,
    val spectrumBands: List<Float> = List(32) { 0f },
    val waveformSamples: List<Float> = List(48) { 0f },
    val paBandDb: Float = -70f,
    val snrDb: Float = 0f,
    val confidence: Float = 0f,
    val sustainedSeconds: Float = 0f,
    val sustainedTargetSeconds: Int = 3,
    val proximity: TruckProximity = TruckProximity.QUIET,
    val matchedLabel: String = "Monitoring 300–3,400 Hz PA band",
    val alertActive: Boolean = false,
    val alertEventId: Long? = null,
    val alertTimestampMs: Long? = null,
    val simulatorPhaseText: String = "",
    val errorMessage: String? = null
) {
    val confidencePercent: Int
        get() = (confidence * 100f).toInt().coerceIn(0, 100)

    val sustainedProgress: Float
        get() = (sustainedSeconds / sustainedTargetSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
}
