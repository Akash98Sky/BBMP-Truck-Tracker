package com.example.scheduler

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.BbmpApplication
import com.example.domain.model.BengaluruWasteSchedule
import com.example.service.AudioMonitorStateHub
import com.example.service.NotificationHelper
import com.example.service.TruckListeningService

class WindowBoundaryWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as BbmpApplication
        val settings = app.settingsRepository.getCurrentSettings()
        if (!settings.autoScheduleEnabled) return Result.success()

        val action = inputData.getString(KEY_BOUNDARY_ACTION) ?: ACTION_SYNC_CHECK
        val status = BengaluruWasteSchedule.computeWindowCountdown(settings)

        when (action) {
            WindowScheduler.ACTION_WINDOW_START -> {
                if (status.isInsideWindow) {
                    ScheduleAlarmReceiver.tryStartListeningOrNotify(applicationContext, settings)
                }
                WindowScheduler.syncSchedule(applicationContext, settings)
            }
            WindowScheduler.ACTION_WINDOW_STOP -> {
                if (!status.isInsideWindow) {
                    NotificationHelper.cancelWindowStartAlarm(applicationContext)
                    TruckListeningService.stopListening(applicationContext)
                }
                WindowScheduler.syncSchedule(applicationContext, settings)
            }
            else -> {
                val currentlyListening = AudioMonitorStateHub.state.value.isListening
                if (status.isInsideWindow && !currentlyListening) {
                    ScheduleAlarmReceiver.tryStartListeningOrNotify(applicationContext, settings)
                } else if (!status.isInsideWindow && currentlyListening && !AudioMonitorStateHub.state.value.isSimulating) {
                    NotificationHelper.cancelWindowStartAlarm(applicationContext)
                    TruckListeningService.stopListening(applicationContext)
                }
            }
        }
        return Result.success()
    }

    companion object {
        const val KEY_BOUNDARY_ACTION = "boundary_action"
        const val ACTION_SYNC_CHECK = "sync_check"
    }
}
