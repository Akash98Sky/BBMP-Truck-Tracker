package com.example.scheduler

import android.Manifest
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.BbmpApplication
import com.example.domain.model.BengaluruWasteSchedule
import com.example.domain.model.TrackerSettings
import com.example.service.AudioMonitorStateHub
import com.example.service.NotificationHelper
import com.example.service.TruckListeningService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScheduleAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as BbmpApplication
                val settings = app.settingsRepository.getCurrentSettings()

                when (action) {
                    WindowScheduler.ACTION_WINDOW_START -> {
                        if (settings.autoScheduleEnabled) {
                            tryStartListeningOrNotify(context, settings)
                        }
                        WindowScheduler.syncSchedule(context, settings)
                    }

                    WindowScheduler.ACTION_WINDOW_STOP -> {
                        NotificationHelper.cancelWindowStartAlarm(context)
                        TruckListeningService.stopListening(context)
                        WindowScheduler.syncSchedule(context, settings)
                    }

                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> {
                        WindowScheduler.syncSchedule(context, settings)
                        val status = BengaluruWasteSchedule.computeWindowCountdown(settings)
                        if (settings.autoScheduleEnabled && status.isInsideWindow) {
                            tryStartListeningOrNotify(context, settings)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private fun isAppInForeground(): Boolean {
            return runCatching {
                val processInfo = ActivityManager.RunningAppProcessInfo()
                ActivityManager.getMyMemoryState(processInfo)
                processInfo.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            }.getOrDefault(false)
        }

        private fun buildWindowKey(settings: TrackerSettings): String {
            val dateKey = BengaluruWasteSchedule.getTodayGuidance().dateKey
            return "$dateKey:${settings.windowStartMinutes}-${settings.windowEndMinutes}"
        }

        suspend fun tryStartListeningOrNotify(context: Context, settings: TrackerSettings) {
            val app = context.applicationContext as BbmpApplication
            val windowKey = buildWindowKey(settings)

            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                if (app.settingsRepository.claimWindowAlarmIfNotFired(windowKey)) {
                    NotificationHelper.showWindowStartFallbackNotification(context)
                }
                return
            }
            if (AudioMonitorStateHub.state.value.isListening) return

            // Android 14+ (API 34+) strictly blocks starting a `microphone` foreground service
            // from the background with SecurityException. Ring the alarm ONCE per window key
            // so WorkManager fallback never re-rings after the user swipes/dismisses it.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !isAppInForeground()) {
                if (app.settingsRepository.claimWindowAlarmIfNotFired(windowKey)) {
                    NotificationHelper.showWindowStartFallbackNotification(context)
                }
                return
            }

            try {
                TruckListeningService.startListening(context, fromSchedule = true)
            } catch (_: Exception) {
                if (app.settingsRepository.claimWindowAlarmIfNotFired(windowKey)) {
                    NotificationHelper.showWindowStartFallbackNotification(context)
                }
            }
        }
    }
}
