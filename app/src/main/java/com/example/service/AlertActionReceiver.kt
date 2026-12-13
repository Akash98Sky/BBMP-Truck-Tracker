package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.BbmpApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlertActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP_LISTENING -> {
                NotificationHelper.stopAlarmStreamAlert(context)
                TruckListeningService.stopListening(context)
            }

            ACTION_DISMISS_ALERT -> {
                NotificationHelper.cancelArrivalAlert(context)
                AudioMonitorStateHub.update { it.copy(alertActive = false) }
            }

            ACTION_SILENCE_WINDOW_ALARM -> {
                NotificationHelper.cancelWindowStartAlarm(context)
            }

            ACTION_MARK_COLLECTED -> {
                val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L).takeIf { it > 0L }
                NotificationHelper.cancelArrivalAlert(context)
                AudioMonitorStateHub.update { it.copy(alertActive = false) }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val app = context.applicationContext as BbmpApplication
                        val settings = app.settingsRepository.getCurrentSettings()
                        app.trackerRepository.markCollected(
                            eventId = eventId,
                            swapAlternateWasteDay = settings.swapAlternateWasteDay
                        )
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_STOP_LISTENING = "com.example.action.STOP_LISTENING"
        const val ACTION_DISMISS_ALERT = "com.example.action.DISMISS_ALERT"
        const val ACTION_SILENCE_WINDOW_ALARM = "com.example.action.SILENCE_WINDOW_ALARM"
        const val ACTION_MARK_COLLECTED = "com.example.action.MARK_COLLECTED"
        const val EXTRA_EVENT_ID = "extra_event_id"
    }
}
