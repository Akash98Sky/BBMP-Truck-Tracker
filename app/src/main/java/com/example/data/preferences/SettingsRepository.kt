package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.DetectionMode
import com.example.domain.model.TrackerSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.bbmpDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "namma_bbmp_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val WINDOW_START_MIN = intPreferencesKey("window_start_minutes")
        val WINDOW_END_MIN = intPreferencesKey("window_end_minutes")
        val AUTO_SCHEDULE = booleanPreferencesKey("auto_schedule_enabled")
        val DETECTION_MODE = stringPreferencesKey("detection_mode")
        val ACTIVE_JINGLE_ID = longPreferencesKey("active_jingle_id")
        val NOISE_FLOOR_DB = floatPreferencesKey("noise_floor_db")
        val HAS_CALIBRATED = booleanPreferencesKey("has_calibrated_noise")
        val SENSITIVITY_THRESHOLD = floatPreferencesKey("sensitivity_threshold")
        val SUSTAINED_SECONDS = intPreferencesKey("sustained_seconds_required")
        val WAKE_ALARM_MODE = booleanPreferencesKey("wake_alarm_mode_enabled")
        val SIMULATOR_AUDIO = booleanPreferencesKey("simulator_play_audio")
        val LAST_WINDOW_ALARM_KEY = stringPreferencesKey("last_window_alarm_key")
        val SWAP_ALTERNATE_WASTE_DAY = booleanPreferencesKey("swap_alternate_waste_day")
    }

    val settingsFlow: Flow<TrackerSettings> = context.bbmpDataStore.data.map { prefs ->
        TrackerSettings(
            windowStartMinutes = prefs[Keys.WINDOW_START_MIN] ?: (6 * 60 + 30),
            windowEndMinutes = prefs[Keys.WINDOW_END_MIN] ?: (9 * 60 + 30),
            autoScheduleEnabled = prefs[Keys.AUTO_SCHEDULE] ?: true,
            detectionMode = DetectionMode.fromName(prefs[Keys.DETECTION_MODE]),
            activeJingleId = prefs[Keys.ACTIVE_JINGLE_ID]?.takeIf { it > 0L },
            noiseFloorDb = prefs[Keys.NOISE_FLOOR_DB] ?: -54f,
            hasCalibratedNoise = prefs[Keys.HAS_CALIBRATED] ?: false,
            sensitivityThreshold = prefs[Keys.SENSITIVITY_THRESHOLD] ?: 0.62f,
            sustainedSecondsRequired = prefs[Keys.SUSTAINED_SECONDS] ?: 3,
            wakeAlarmModeEnabled = prefs[Keys.WAKE_ALARM_MODE] ?: false,
            simulatorPlayAudio = prefs[Keys.SIMULATOR_AUDIO] ?: true,
            swapAlternateWasteDay = prefs[Keys.SWAP_ALTERNATE_WASTE_DAY] ?: false
        )
    }

    suspend fun getCurrentSettings(): TrackerSettings = settingsFlow.first()

    suspend fun updateWindow(startMinutes: Int, endMinutes: Int) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.WINDOW_START_MIN] = startMinutes.coerceIn(0, 1439)
            prefs[Keys.WINDOW_END_MIN] = endMinutes.coerceIn(0, 1439)
            prefs.remove(Keys.LAST_WINDOW_ALARM_KEY)
        }
    }

    /**
     * Atomically checks and records whether the window-start alarm already fired for [windowKey].
     * Returns true ONLY for the first caller (e.g. AlarmManager), preventing WorkManager fallback
     * from re-ringing the alarm after the user has dismissed or swiped the notification.
     */
    suspend fun claimWindowAlarmIfNotFired(windowKey: String): Boolean {
        var claimed = false
        context.bbmpDataStore.edit { prefs ->
            if (prefs[Keys.LAST_WINDOW_ALARM_KEY] != windowKey) {
                prefs[Keys.LAST_WINDOW_ALARM_KEY] = windowKey
                claimed = true
            }
        }
        return claimed
    }

    suspend fun setAutoScheduleEnabled(enabled: Boolean) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.AUTO_SCHEDULE] = enabled
        }
    }

    suspend fun setDetectionMode(mode: DetectionMode) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.DETECTION_MODE] = mode.name
        }
    }

    suspend fun setActiveJingleId(id: Long?) {
        context.bbmpDataStore.edit { prefs ->
            if (id == null) {
                prefs.remove(Keys.ACTIVE_JINGLE_ID)
            } else {
                prefs[Keys.ACTIVE_JINGLE_ID] = id
            }
        }
    }

    suspend fun saveNoiseFloor(noiseFloorDb: Float) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.NOISE_FLOOR_DB] = noiseFloorDb.coerceIn(-85f, -20f)
            prefs[Keys.HAS_CALIBRATED] = true
        }
    }

    suspend fun setSensitivityThreshold(threshold: Float) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.SENSITIVITY_THRESHOLD] = threshold.coerceIn(0.40f, 0.90f)
        }
    }

    suspend fun setSustainedSecondsRequired(seconds: Int) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.SUSTAINED_SECONDS] = seconds.coerceIn(2, 8)
        }
    }

    suspend fun setWakeAlarmModeEnabled(enabled: Boolean) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.WAKE_ALARM_MODE] = enabled
        }
    }

    suspend fun setSimulatorPlayAudio(playAudio: Boolean) {
        context.bbmpDataStore.edit { prefs ->
            prefs[Keys.SIMULATOR_AUDIO] = playAudio
        }
    }

    suspend fun toggleSwapAlternateWasteDay(): Boolean {
        var newValue = false
        context.bbmpDataStore.edit { prefs ->
            newValue = !(prefs[Keys.SWAP_ALTERNATE_WASTE_DAY] ?: false)
            prefs[Keys.SWAP_ALTERNATE_WASTE_DAY] = newValue
        }
        return newValue
    }
}
