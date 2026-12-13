package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.BbmpApplication
import com.example.audio.AudioDspEngine
import com.example.audio.BbmpJingleDetector
import com.example.data.repository.DecodedJingleTemplate
import com.example.domain.model.TrackerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground microphone service (`foregroundServiceType="microphone"`) that captures
 * 16 kHz mono 16-bit PCM via [AudioRecord], runs the offline [BbmpJingleDetector] DSP
 * pipeline, publishes live telemetry to [AudioMonitorStateHub], and triggers high-priority
 * arrival notifications + Room log entries upon sustained detection.
 */
class TruckListeningService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var calibrationJob: Job? = null
    private var settingsJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val isCaptureActive = AtomicBoolean(false)
    @Volatile
    private var activeSessionId: Long = -1L
    @Volatile
    private var activeAudioRecord: AudioRecord? = null

    private val detector = BbmpJingleDetector()
    @Volatile
    private var currentSettings: TrackerSettings = TrackerSettings()
    @Volatile
    private var loadedTemplates: List<DecodedJingleTemplate> = emptyList()

    private val app: BbmpApplication
        get() = application as BbmpApplication

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        observeSettingsAndTemplates()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val fromSchedule = intent?.getBooleanExtra(EXTRA_STARTED_FROM_SCHEDULE, false) == true
        when (intent?.action) {
            ACTION_STOP_LISTENING -> {
                stopAllAndFinish()
                return START_NOT_STICKY
            }
            ACTION_CALIBRATE_NOISE -> {
                startNoiseCalibration()
                return START_NOT_STICKY
            }
            ACTION_START_LISTENING, null -> {
                startLiveListening(fromSchedule = fromSchedule)
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    private fun observeSettingsAndTemplates() {
        settingsJob?.cancel()
        settingsJob = serviceScope.launch {
            app.settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                loadedTemplates = app.trackerRepository.loadDecodedTemplates(settings.activeJingleId)
            }
        }
    }

    private fun startForegroundCompat(
        statusLine: String? = null,
        fromSchedule: Boolean = false
    ): Boolean {
        val notification = NotificationHelper.buildListeningNotification(
            context = this,
            mode = currentSettings.detectionMode,
            statusLine = statusLine
        )
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceCompat.startForeground(
                    this,
                    NotificationHelper.NOTIFICATION_ID_LISTENING,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NotificationHelper.NOTIFICATION_ID_LISTENING, notification)
            }
            true
        } catch (e: SecurityException) {
            if (fromSchedule) {
                // Android 14+ blocks background microphone FGS starts; fall back to one-tap notification
                NotificationHelper.showWindowStartFallbackNotification(this)
                AudioMonitorStateHub.update { it.copy(isListening = false, errorMessage = null) }
            } else {
                AudioMonitorStateHub.update {
                    it.copy(
                        isListening = false,
                        errorMessage = "Android blocked microphone activation. Keep the app open and tap Listen Now."
                    )
                }
            }
            false
        } catch (e: Exception) {
            if (fromSchedule) {
                NotificationHelper.showWindowStartFallbackNotification(this)
                AudioMonitorStateHub.update { it.copy(isListening = false, errorMessage = null) }
            } else {
                AudioMonitorStateHub.update {
                    it.copy(
                        isListening = false,
                        errorMessage = "Could not start microphone service. Please try tapping Listen Now again."
                    )
                }
            }
            false
        }
    }

    private fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun startLiveListening(fromSchedule: Boolean = false) {
        if (!hasRecordAudioPermission()) {
            if (fromSchedule) {
                NotificationHelper.showWindowStartFallbackNotification(this)
            } else {
                AudioMonitorStateHub.update {
                    it.copy(
                        isListening = false,
                        errorMessage = "Microphone permission is required to listen for the BBMP truck."
                    )
                }
            }
            stopSelf()
            return
        }

        if (!startForegroundCompat(fromSchedule = fromSchedule)) {
            stopSelf()
            return
        }

        NotificationHelper.cancelWindowStartAlarm(this)
        acquirePartialWakeLock()
        calibrationJob?.cancel()
        if (captureJob?.isActive == true && isCaptureActive.get()) return

        val sessionId = AudioMonitorStateHub.beginSession()
        activeSessionId = sessionId
        isCaptureActive.set(true)
        detector.reset()
        AudioMonitorStateHub.updateForSession(sessionId) {
            it.copy(
                isListening = true,
                isSimulating = false,
                isCalibrating = false,
                errorMessage = null,
                matchedLabel = "Listening on 300–3,400 Hz PA band..."
            )
        }

        captureJob = serviceScope.launch {
            runAudioRecordLoop(sessionId)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runAudioRecordLoop(sessionId: Long) {
        val sampleRate = AudioDspEngine.SAMPLE_RATE
        val fftSize = AudioDspEngine.FFT_SIZE
        val hopSize = AudioDspEngine.HOP_SIZE
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(fftSize * 4)

        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            AudioMonitorStateHub.updateForSession(sessionId) {
                it.copy(
                    isListening = false,
                    errorMessage = "Microphone hardware busy or unavailable."
                )
            }
            stopAllAndFinish()
            return
        }

        activeAudioRecord = audioRecord
        val hopBuffer = ShortArray(hopSize)
        val slidingFrame = ShortArray(fftSize)

        try {
            audioRecord.startRecording()
            while (
                currentCoroutineContext().isActive &&
                isCaptureActive.get() &&
                AudioMonitorStateHub.isSessionCurrent(sessionId)
            ) {
                val read = audioRecord.read(hopBuffer, 0, hopSize)
                if (!currentCoroutineContext().isActive ||
                    !isCaptureActive.get() ||
                    !AudioMonitorStateHub.isSessionCurrent(sessionId)
                ) {
                    break
                }
                if (read <= 0) continue

                // Shift previous half-frame left and append new hop (50% overlap)
                System.arraycopy(slidingFrame, hopSize, slidingFrame, 0, hopSize)
                System.arraycopy(hopBuffer, 0, slidingFrame, hopSize, minOf(read, hopSize))

                val settings = currentSettings
                val templates = loadedTemplates
                val out = detector.processFrame(slidingFrame, settings, templates)

                if (!isCaptureActive.get() || !AudioMonitorStateHub.isSessionCurrent(sessionId)) {
                    break
                }

                var triggeredEventId: Long? = null
                var triggeredTime: Long? = null
                if (out.triggerAlertNow) {
                    val eventId = app.trackerRepository.recordDetection(
                        isSimulated = false,
                        mode = settings.detectionMode,
                        peakConfidence = out.confidence,
                        peakDb = out.features.paBandDb,
                        proximity = out.proximity,
                        jingleLabel = out.matchedLabel,
                        swapAlternateWasteDay = settings.swapAlternateWasteDay
                    )
                    triggeredEventId = eventId
                    triggeredTime = System.currentTimeMillis()
                    NotificationHelper.showArrivalAlert(
                        context = this@TruckListeningService,
                        eventId = eventId,
                        confidencePercent = (out.confidence * 100f).toInt(),
                        proximity = out.proximity,
                        matchedLabel = out.matchedLabel,
                        wakeAlarmMode = settings.wakeAlarmModeEnabled,
                        isSimulated = false
                    )
                }

                AudioMonitorStateHub.updateForSession(sessionId) { prev ->
                    prev.copy(
                        isListening = true,
                        isSimulating = false,
                        isCalibrating = false,
                        spectrumBands = out.features.visualSpectrum32,
                        waveformSamples = out.features.waveform48,
                        paBandDb = out.features.paBandDb,
                        snrDb = out.snrDb,
                        confidence = out.confidence,
                        sustainedSeconds = out.sustainedSeconds,
                        sustainedTargetSeconds = settings.sustainedSecondsRequired,
                        proximity = out.proximity,
                        matchedLabel = out.matchedLabel,
                        alertActive = prev.alertActive || out.triggerAlertNow,
                        alertEventId = triggeredEventId ?: prev.alertEventId,
                        alertTimestampMs = triggeredTime ?: prev.alertTimestampMs,
                        errorMessage = null
                    )
                }
            }
        } catch (e: Exception) {
            if (isCaptureActive.get() && AudioMonitorStateHub.isSessionCurrent(sessionId)) {
                AudioMonitorStateHub.updateForSession(sessionId) {
                    it.copy(
                        isListening = false,
                        errorMessage = "Audio capture stopped: ${e.localizedMessage ?: "error"}"
                    )
                }
            }
        } finally {
            if (activeAudioRecord === audioRecord) {
                activeAudioRecord = null
            }
            runCatching { audioRecord.stop() }
            runCatching { audioRecord.release() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startNoiseCalibration() {
        val wasListening = captureJob?.isActive == true
        if (!hasRecordAudioPermission()) {
            AudioMonitorStateHub.update {
                it.copy(
                    isCalibrating = false,
                    errorMessage = "Grant microphone permission to calibrate room noise."
                )
            }
            if (!wasListening) stopSelf()
            return
        }

        if (!startForegroundCompat("Calibrating 3-second ambient room noise...")) {
            stopSelf()
            return
        }

        captureJob?.cancel()
        calibrationJob?.cancel()
        calibrationJob = serviceScope.launch {
            val sampleRate = AudioDspEngine.SAMPLE_RATE
            val fftSize = AudioDspEngine.FFT_SIZE
            val hopSize = AudioDspEngine.HOP_SIZE
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(fftSize * 4)

            val audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )

            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                AudioMonitorStateHub.update {
                    it.copy(isCalibrating = false, errorMessage = "Unable to open microphone for calibration.")
                }
                if (!wasListening) stopAllAndFinish()
                return@launch
            }

            val localDsp = AudioDspEngine()
            val hopBuf = ShortArray(hopSize)
            val frame = ShortArray(fftSize)
            val totalFrames = 94 // ~3.0 seconds @ 31.25 fps
            val dbSamples = mutableListOf<Float>()

            try {
                audioRecord.startRecording()
                for (i in 0 until totalFrames) {
                    if (!isActive) break
                    val read = audioRecord.read(hopBuf, 0, hopSize)
                    if (read <= 0) continue
                    System.arraycopy(frame, hopSize, frame, 0, hopSize)
                    System.arraycopy(hopBuf, 0, frame, hopSize, minOf(read, hopSize))
                    val feat = localDsp.analyzeFrame(frame)
                    dbSamples.add(feat.paBandDb)
                    AudioMonitorStateHub.update {
                        it.copy(
                            isCalibrating = true,
                            calibrationProgress = (i + 1).toFloat() / totalFrames.toFloat(),
                            paBandDb = feat.paBandDb,
                            spectrumBands = feat.visualSpectrum32,
                            waveformSamples = feat.waveform48,
                            matchedLabel = "Measuring room ambient floor..."
                        )
                    }
                }

                if (dbSamples.isNotEmpty()) {
                    dbSamples.sort()
                    // 70th percentile ambient PA-band noise floor
                    val p70Idx = ((dbSamples.size - 1) * 0.70f).toInt().coerceIn(0, dbSamples.lastIndex)
                    val calibratedFloor = dbSamples[p70Idx].coerceIn(-75f, -25f)
                    app.settingsRepository.saveNoiseFloor(calibratedFloor)
                }
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
                AudioMonitorStateHub.update {
                    it.copy(isCalibrating = false, calibrationProgress = 0f)
                }
            }

            if (wasListening) {
                startLiveListening()
            } else {
                stopAllAndFinish()
            }
        }
    }

    private fun acquirePartialWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NammaBBMP::ListeningWakeLock").apply {
            setReferenceCounted(false)
            // Max 4 hours safety cap per wake lock acquisition
            acquire(4 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun stopAudioCaptureImmediately() {
        isCaptureActive.set(false)
        AudioMonitorStateHub.resetToIdleIfSession(activeSessionId, keepAlert = true)
        runCatching { activeAudioRecord?.stop() }
        captureJob?.cancel()
        calibrationJob?.cancel()
    }

    private fun stopAllAndFinish() {
        stopAudioCaptureImmediately()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopAudioCaptureImmediately()
        settingsJob?.cancel()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_LISTENING = "com.example.service.START_LISTENING"
        const val ACTION_STOP_LISTENING = "com.example.service.STOP_LISTENING"
        const val ACTION_CALIBRATE_NOISE = "com.example.service.CALIBRATE_NOISE"
        const val EXTRA_STARTED_FROM_SCHEDULE = "extra_started_from_schedule"

        fun startListening(context: Context, fromSchedule: Boolean = false) {
            val intent = Intent(context, TruckListeningService::class.java).apply {
                action = ACTION_START_LISTENING
                putExtra(EXTRA_STARTED_FROM_SCHEDULE, fromSchedule)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopListening(context: Context) {
            // Immediately invalidate session and flip UI to idle so in-flight frames can't re-enable it
            AudioMonitorStateHub.resetToIdle(keepAlert = true)
            context.stopService(Intent(context, TruckListeningService::class.java))
        }

        fun startCalibration(context: Context) {
            val intent = Intent(context, TruckListeningService::class.java).apply {
                action = ACTION_CALIBRATE_NOISE
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
