package com.example.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.domain.model.BengaluruWasteSchedule
import com.example.domain.model.TrackerSettings
import java.util.concurrent.TimeUnit

/**
 * Coordinates automatic daily From–To active listening boundaries using:
 * 1. Exact [AlarmManager] (`setExactAndAllowWhileIdle`) when permitted
 * 2. Inexact [AlarmManager] (`setAndAllowWhileIdle`) + [WorkManager] one-time & periodic fallback
 *    when exact alarms are not granted or throttled by OEM battery managers.
 */
object WindowScheduler {

    const val ACTION_WINDOW_START = "com.example.scheduler.ACTION_WINDOW_START"
    const val ACTION_WINDOW_STOP = "com.example.scheduler.ACTION_WINDOW_STOP"

    private const val REQ_CODE_START = 4101
    private const val REQ_CODE_STOP = 4102
    private const val WORK_START_UNIQUE = "bbmp_window_start_work"
    private const val WORK_STOP_UNIQUE = "bbmp_window_stop_work"
    private const val WORK_PERIODIC_GUARD = "bbmp_window_periodic_guard"

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return am.canScheduleExactAlarms()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun syncSchedule(context: Context, settings: TrackerSettings) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val wm = WorkManager.getInstance(context)

        val startPi = createBoundaryPendingIntent(context, ACTION_WINDOW_START, REQ_CODE_START)
        val stopPi = createBoundaryPendingIntent(context, ACTION_WINDOW_STOP, REQ_CODE_STOP)

        if (!settings.autoScheduleEnabled) {
            am.cancel(startPi)
            am.cancel(stopPi)
            wm.cancelUniqueWork(WORK_START_UNIQUE)
            wm.cancelUniqueWork(WORK_STOP_UNIQUE)
            wm.cancelUniqueWork(WORK_PERIODIC_GUARD)
            return
        }

        val now = System.currentTimeMillis()
        val nextStartMs = BengaluruWasteSchedule.computeNextTriggerMillis(settings.windowStartMinutes, now)
        val nextStopMs = BengaluruWasteSchedule.computeNextTriggerMillis(settings.windowEndMinutes, now)

        val exactAllowed = canScheduleExactAlarms(context)
        scheduleAlarm(am, nextStartMs, startPi, exactAllowed)
        if (!settings.isAllDay) {
            scheduleAlarm(am, nextStopMs, stopPi, exactAllowed)
        } else {
            am.cancel(stopPi)
        }

        // WorkManager fallback for start & stop boundaries
        val startDelayMs = (nextStartMs - now).coerceAtLeast(1_000L)
        val startWork = OneTimeWorkRequestBuilder<WindowBoundaryWorker>()
            .setInitialDelay(startDelayMs, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(WindowBoundaryWorker.KEY_BOUNDARY_ACTION to ACTION_WINDOW_START))
            .build()
        wm.enqueueUniqueWork(WORK_START_UNIQUE, ExistingWorkPolicy.REPLACE, startWork)

        if (!settings.isAllDay) {
            val stopDelayMs = (nextStopMs - now).coerceAtLeast(1_000L)
            val stopWork = OneTimeWorkRequestBuilder<WindowBoundaryWorker>()
                .setInitialDelay(stopDelayMs, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(WindowBoundaryWorker.KEY_BOUNDARY_ACTION to ACTION_WINDOW_STOP))
                .build()
            wm.enqueueUniqueWork(WORK_STOP_UNIQUE, ExistingWorkPolicy.REPLACE, stopWork)
        } else {
            wm.cancelUniqueWork(WORK_STOP_UNIQUE)
        }

        // Periodic 15-minute safety net worker
        val guardWork = PeriodicWorkRequestBuilder<WindowBoundaryWorker>(15, TimeUnit.MINUTES)
            .setInputData(workDataOf(WindowBoundaryWorker.KEY_BOUNDARY_ACTION to WindowBoundaryWorker.ACTION_SYNC_CHECK))
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK_PERIODIC_GUARD,
            ExistingPeriodicWorkPolicy.UPDATE,
            guardWork
        )
    }

    private fun scheduleAlarm(
        am: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent,
        exactAllowed: Boolean
    ) {
        try {
            if (exactAllowed) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    private fun createBoundaryPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
