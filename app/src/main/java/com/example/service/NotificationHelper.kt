package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.model.DetectionMode
import com.example.domain.model.TruckProximity

object NotificationHelper {

    const val CHANNEL_LISTENING = "bbmp_listening_channel"
    const val CHANNEL_ALERT_NORMAL = "bbmp_alert_normal_channel"
    private const val LEGACY_CHANNEL_ALERT_WAKE = "bbmp_alert_wake_channel"
    // Silent high-priority alarm channel so our synchronized Ringtone player is the SOLE audio source
    // and swiping/dismissing the notification ALWAYS stops the alarm sound immediately.
    const val CHANNEL_ALERT_WAKE = "bbmp_alert_wake_channel_v2"

    const val NOTIFICATION_ID_LISTENING = 1001
    const val NOTIFICATION_ID_ARRIVAL_ALERT = 2002
    const val NOTIFICATION_ID_WINDOW_REMINDER = 3003

    private val alarmLock = Any()
    @Volatile
    private var activeAlarmRingtone: Ringtone? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoStopAlarmRunnable = Runnable { stopAlarmStreamAlert() }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Remove legacy wake channel that played its own overlapping system alarm sound
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ALERT_WAKE) }

        val listeningChannel = NotificationChannel(
            CHANNEL_LISTENING,
            context.getString(R.string.channel_listening_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_listening_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val normalSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val normalAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alertNormalChannel = NotificationChannel(
            CHANNEL_ALERT_NORMAL,
            context.getString(R.string.channel_alert_normal_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alert_normal_desc)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 200, 450, 200, 450)
            setSound(normalSound, normalAttrs)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val alertWakeChannel = NotificationChannel(
            CHANNEL_ALERT_WAKE,
            context.getString(R.string.channel_alert_wake_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alert_wake_desc)
            // Keep channel silent & non-vibrating so NotificationHelper's managed Ringtone + Vibrator
            // is the single controllable audio source and never double-plays or outlives swipe/dismiss.
            enableVibration(false)
            setSound(null, null)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannel(listeningChannel)
        manager.createNotificationChannel(alertNormalChannel)
        manager.createNotificationChannel(alertWakeChannel)
    }

    fun buildListeningNotification(
        context: Context,
        mode: DetectionMode,
        statusLine: String? = null
    ): Notification {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getBroadcast(
            context,
            11,
            Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_STOP_LISTENING
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val defaultBody = if (mode == DetectionMode.CUSTOM_JINGLE) {
            context.getString(R.string.notif_listening_body_custom)
        } else {
            context.getString(R.string.notif_listening_body_pa)
        }

        return NotificationCompat.Builder(context, CHANNEL_LISTENING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notif_listening_title))
            .setContentText(statusLine ?: defaultBody)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                context.getString(R.string.notif_action_stop),
                stopIntent
            )
            .build()
    }

    fun showArrivalAlert(
        context: Context,
        eventId: Long,
        confidencePercent: Int,
        proximity: TruckProximity,
        matchedLabel: String,
        wakeAlarmMode: Boolean,
        isSimulated: Boolean
    ) {
        ensureChannels(context)
        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

        // Trigger managed alarm-stream playback & vibration when Wake/Alarm Mode is enabled
        if (wakeAlarmMode) {
            playAlarmStreamAlert(context, looping = true, autoStopMs = 20_000L)
        }
        vibrateTruckAlert(context, wakeAlarmMode)

        if (!canNotify) return

        val openIntent = PendingIntent.getActivity(
            context,
            20,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val collectedIntent = PendingIntent.getBroadcast(
            context,
            21,
            Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_MARK_COLLECTED
                putExtra(AlertActionReceiver.EXTRA_EVENT_ID, eventId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = PendingIntent.getBroadcast(
            context,
            22,
            Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_DISMISS_ALERT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val swipeDismissIntent = PendingIntent.getBroadcast(
            context,
            23,
            Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_DISMISS_ALERT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = if (wakeAlarmMode) CHANNEL_ALERT_WAKE else CHANNEL_ALERT_NORMAL
        val titlePrefix = if (isSimulated) "[Test] " else ""
        val title = "${titlePrefix}${context.getString(R.string.notif_alert_title)} (${proximity.displayTitle})"
        val body = context.getString(
            R.string.notif_alert_body_format,
            matchedLabel,
            confidencePercent,
            if (wakeAlarmMode) "Wake Alarm Mode" else "Standard Alert"
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(if (wakeAlarmMode) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openIntent)
            .setDeleteIntent(swipeDismissIntent)
            .addAction(
                android.R.drawable.checkbox_on_background,
                context.getString(R.string.notif_action_mark_collected),
                collectedIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.notif_action_dismiss),
                dismissIntent
            )
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_ARRIVAL_ALERT, notification)
        }
    }

    fun showWindowStartFallbackNotification(context: Context) {
        ensureChannels(context)

        // Single managed alarm stream & vibration so swiping/closing stops it immediately
        playAlarmStreamAlert(context, looping = true, autoStopMs = 25_000L)
        vibrateTruckAlert(context, wakeAlarmMode = true)

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!canNotify) return

        val openIntent = PendingIntent.getActivity(
            context,
            30,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("auto_start_listening", true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val silenceIntent = PendingIntent.getBroadcast(
            context,
            31,
            Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_SILENCE_WINDOW_ALARM
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val swipeSilenceIntent = PendingIntent.getBroadcast(
            context,
            32,
            Intent(context, AlertActionReceiver::class.java).apply {
                action = AlertActionReceiver.ACTION_SILENCE_WINDOW_ALARM
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERT_WAKE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("BBMP Morning Window Started")
            .setContentText("Alarm ringing • Tap to activate live microphone radar for the truck.")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Your scheduled BBMP listening window has started. Tap Start Listening to activate the live microphone radar.")
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .setDeleteIntent(swipeSilenceIntent)
            .addAction(
                android.R.drawable.ic_btn_speak_now,
                "Start Listening",
                openIntent
            )
            .addAction(
                android.R.drawable.ic_lock_silent_mode,
                "Silence Alarm",
                silenceIntent
            )
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_WINDOW_REMINDER, notification)
        }
    }

    fun cancelWindowStartAlarm(context: Context) {
        stopAlarmStreamAlert(context)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_WINDOW_REMINDER)
    }

    fun cancelArrivalAlert(context: Context) {
        stopAlarmStreamAlert(context)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_ARRIVAL_ALERT)
    }

    fun playAlarmStreamAlert(
        context: Context,
        looping: Boolean = false,
        autoStopMs: Long = 20_000L
    ) {
        synchronized(alarmLock) {
            stopAlarmLocked(context)
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ringtone.isLooping = looping
                }
                ringtone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                activeAlarmRingtone = ringtone
                ringtone.play()
                if (autoStopMs > 0L) {
                    mainHandler.postDelayed(autoStopAlarmRunnable, autoStopMs)
                }
            }
        }
    }

    fun stopAlarmStreamAlert(context: Context? = null) {
        synchronized(alarmLock) {
            stopAlarmLocked(context)
        }
    }

    private fun stopAlarmLocked(context: Context?) {
        mainHandler.removeCallbacks(autoStopAlarmRunnable)
        runCatching {
            activeAlarmRingtone?.stop()
        }
        activeAlarmRingtone = null
        if (context != null) {
            cancelVibration(context)
        }
    }

    private fun cancelVibration(context: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.cancel()
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                vibrator.cancel()
            }
        }
    }

    private fun vibrateTruckAlert(context: Context, wakeAlarmMode: Boolean) {
        runCatching {
            val pattern = if (wakeAlarmMode) {
                longArrayOf(0, 450, 180, 500, 180, 600)
            } else {
                longArrayOf(0, 300, 150, 350)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, -1)
                }
            }
        }
    }
}
