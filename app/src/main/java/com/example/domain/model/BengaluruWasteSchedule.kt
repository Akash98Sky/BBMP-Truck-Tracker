package com.example.domain.model

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class WasteStreamType(
    val title: String,
    val binColorName: String,
    val scheduleSummary: String,
    val examples: String
) {
    WET(
        title = "Wet Waste",
        binColorName = "Green Bin",
        scheduleSummary = "Alternate Days",
        examples = "Fruit & vegetable peels, cooked food, tea leaves, coffee grounds, flowers"
    ),
    DRY(
        title = "Dry Waste",
        binColorName = "Blue Bin / Bag",
        scheduleSummary = "Alternate Days",
        examples = "Clean plastic covers, bottles, paper, cardboard, cartons, glass, metal"
    )
}

data class TodayWasteGuidance(
    val dateKey: String,
    val dayOfWeekName: String,
    val isDryWasteDay: Boolean,
    val tomorrowWasteLabel: String,
    val activeStreamsToday: List<WasteStreamType>,
    val reminderTip: String
)

data class KnownBbmpJingleInfo(
    val id: String,
    val title: String,
    val language: String,
    val acousticTrait: String
)

object BengaluruWasteSchedule {

    val knownJingles: List<KnownBbmpJingleInfo> = listOf(
        KnownBbmpJingleInfo(
            id = "banni_banni",
            title = "Banni Banni / Neene Neene Parody",
            language = "Kannada",
            acousticTrait = "Upbeat 110–130 BPM melodic hook with bright horn-speaker midrange"
        ),
        KnownBbmpJingleInfo(
            id = "kasa_hasiye",
            title = "Kasa Hasiye Erali (Wet & Dry Song)",
            language = "Kannada",
            acousticTrait = "Rhythmic chorus cadence + spoken segregation reminder"
        ),
        KnownBbmpJingleInfo(
            id = "bandevu_mani",
            title = "Bandevu Mani Bagilige",
            language = "Kannada",
            acousticTrait = "Traditional folk melody repeated continuously on PA horn"
        ),
        KnownBbmpJingleInfo(
            id = "gaadi_wala",
            title = "Gaadi Wala Aaya Ghar Se Kachra Nikal",
            language = "Hindi / Mixed",
            acousticTrait = "Strong vocal formant energy in 500–2,600 Hz with steady beat"
        ),
        KnownBbmpJingleInfo(
            id = "bbmp_announce",
            title = "BBMP Swachhata Announcements",
            language = "Kannada & English",
            acousticTrait = "Periodic megaphone voice announcements with 300–3,400 Hz cutoff"
        )
    )

    fun getTodayGuidance(
        calendar: Calendar = Calendar.getInstance(),
        swapAlternateDay: Boolean = false
    ): TodayWasteGuidance {
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val dateKey = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

        val dow = calendar.get(Calendar.DAY_OF_WEEK)
        val dayName = when (dow) {
            Calendar.SUNDAY -> "Sunday"
            Calendar.MONDAY -> "Monday"
            Calendar.TUESDAY -> "Tuesday"
            Calendar.WEDNESDAY -> "Wednesday"
            Calendar.THURSDAY -> "Thursday"
            Calendar.FRIDAY -> "Friday"
            Calendar.SATURDAY -> "Saturday"
            else -> "Today"
        }

        // Timezone- and DST-safe calendar day index so consecutive days strictly alternate Wet <-> Dry
        val utcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val epochDay = utcMidnight.timeInMillis / 86_400_000L
        val baseIsDryDay = (((epochDay % 2L) + 2L) % 2L) == 1L
        val isDryDay = if (swapAlternateDay) !baseIsDryDay else baseIsDryDay

        val tomorrowLabel = if (isDryDay) {
            "Tomorrow: Wet Waste (Green Bin)"
        } else {
            "Tomorrow: Dry Waste (Blue Bin)"
        }

        val activeStreams = if (isDryDay) {
            listOf(WasteStreamType.DRY)
        } else {
            listOf(WasteStreamType.WET)
        }

        val tip = if (isDryDay) {
            "Today is Dry Waste day — keep your Blue bin or bag ready. Wet Waste will be collected tomorrow."
        } else {
            "Today is Wet Waste day — keep your Green bin ready. Dry Waste will be collected tomorrow."
        }

        return TodayWasteGuidance(
            dateKey = dateKey,
            dayOfWeekName = dayName,
            isDryWasteDay = isDryDay,
            tomorrowWasteLabel = tomorrowLabel,
            activeStreamsToday = activeStreams,
            reminderTip = tip
        )
    }

    fun formatMinutesOfDay(minutesOfDay: Int): String {
        val clamped = ((minutesOfDay % 1440) + 1440) % 1440
        val hour24 = clamped / 60
        val minute = clamped % 60
        val amPm = if (hour24 < 12) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%02d:%02d %s", hour12, minute, amPm)
    }

    /**
     * Deterministically resolves 12-hour or 24-hour TimePicker values into minutes of day (0..1439),
     * preventing Material 3 TimePicker 12 AM / 12 PM hour-offset glitches.
     */
    fun resolveMinutesOfDay(
        pickerHour: Int,
        pickerMinute: Int,
        isAfternoon: Boolean,
        is24Hour: Boolean = false
    ): Int {
        val hour24 = if (is24Hour) {
            pickerHour.coerceIn(0, 23)
        } else {
            val hourMod12 = ((pickerHour % 12) + 12) % 12
            if (isAfternoon) hourMod12 + 12 else hourMod12
        }
        return hour24 * 60 + pickerMinute.coerceIn(0, 59)
    }

    fun computeWindowCountdown(
        settings: TrackerSettings,
        nowMillis: Long = System.currentTimeMillis()
    ): WindowCountdownState {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val currentSecOfDay = cal.get(Calendar.HOUR_OF_DAY) * 3600L +
            cal.get(Calendar.MINUTE) * 60L +
            cal.get(Calendar.SECOND)

        if (settings.isAllDay) {
            val remaining = (86400L - currentSecOfDay).coerceAtLeast(1L)
            return WindowCountdownState(
                isInsideWindow = true,
                progress = (currentSecOfDay.toFloat() / 86400f).coerceIn(0f, 1f),
                formattedCountdown = formatDurationHms(remaining),
                statusHeadline = "All-Day Window Active",
                statusSubtext = "Resets at midnight • Continuous monitoring",
                secondsRemaining = remaining
            )
        }

        val startSec = settings.windowStartMinutes * 60L
        val endSec = settings.windowEndMinutes * 60L
        val wrapsMidnight = endSec <= startSec

        val isInside = if (!wrapsMidnight) {
            currentSecOfDay in startSec until endSec
        } else {
            currentSecOfDay >= startSec || currentSecOfDay < endSec
        }

        val totalWindowSec = if (!wrapsMidnight) {
            (endSec - startSec).coerceAtLeast(60L)
        } else {
            ((86400L - startSec) + endSec).coerceAtLeast(60L)
        }

        if (isInside) {
            val elapsed = if (!wrapsMidnight) {
                currentSecOfDay - startSec
            } else if (currentSecOfDay >= startSec) {
                currentSecOfDay - startSec
            } else {
                (86400L - startSec) + currentSecOfDay
            }
            val remaining = (totalWindowSec - elapsed).coerceAtLeast(0L)
            val progress = (elapsed.toFloat() / totalWindowSec.toFloat()).coerceIn(0f, 1f)
            return WindowCountdownState(
                isInsideWindow = true,
                progress = progress,
                formattedCountdown = formatDurationHms(remaining),
                statusHeadline = "Active Listening Window",
                statusSubtext = "Ends at ${formatMinutesOfDay(settings.windowEndMinutes)}",
                secondsRemaining = remaining
            )
        } else {
            val secondsUntilStart = if (currentSecOfDay < startSec) {
                startSec - currentSecOfDay
            } else {
                (86400L - currentSecOfDay) + startSec
            }
            val idleDuration = (86400L - totalWindowSec).coerceAtLeast(60L)
            val idleElapsed = (idleDuration - secondsUntilStart).coerceAtLeast(0L)
            val progress = (idleElapsed.toFloat() / idleDuration.toFloat()).coerceIn(0f, 1f)
            return WindowCountdownState(
                isInsideWindow = false,
                progress = progress,
                formattedCountdown = formatDurationHms(secondsUntilStart),
                statusHeadline = "Next Window Starts In",
                statusSubtext = "${formatMinutesOfDay(settings.windowStartMinutes)} – ${formatMinutesOfDay(settings.windowEndMinutes)}",
                secondsRemaining = secondsUntilStart
            )
        }
    }

    fun formatDurationHms(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun computeNextTriggerMillis(
        minutesOfDay: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
            set(Calendar.MINUTE, minutesOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis + 1_000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }
}
