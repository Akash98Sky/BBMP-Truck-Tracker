package com.example.ui.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BbmpApplication
import com.example.audio.AudioDspEngine
import com.example.audio.AudioFileImporter
import com.example.audio.BbmpJingleDetector
import com.example.audio.BbmpTruckSimulator
import com.example.audio.CustomJingleRecorder
import com.example.audio.JingleAudioPlayer
import com.example.audio.JingleRecordingProgress
import com.example.data.local.JingleProfileEntity
import com.example.data.local.PickupEventEntity
import com.example.domain.model.AudioAnalysisSnapshot
import com.example.domain.model.BengaluruWasteSchedule
import com.example.domain.model.DetectionMode
import com.example.domain.model.SchedulePreset
import com.example.domain.model.TodayWasteGuidance
import com.example.domain.model.TrackerSettings
import com.example.domain.model.WindowCountdownState
import com.example.scheduler.WindowScheduler
import com.example.service.AudioMonitorStateHub
import com.example.service.NotificationHelper
import com.example.service.TruckListeningService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SystemReadinessState(
    val hasMicPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val canScheduleExactAlarms: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = false
)

class TruckTrackerViewModel(application: Application) : AndroidViewModel(application) {

    private val app: BbmpApplication = application as BbmpApplication
    private val settingsRepo = app.settingsRepository
    private val trackerRepo = app.trackerRepository

    val settings: StateFlow<TrackerSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrackerSettings())

    val audioState: StateFlow<AudioAnalysisSnapshot> = AudioMonitorStateHub.state

    val pickupHistory: StateFlow<List<PickupEventEntity>> = trackerRepo.allEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val jingleProfiles: StateFlow<List<JingleProfileEntity>> = trackerRepo.allJingles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayHandover: StateFlow<PickupEventEntity?> = trackerRepo.observeTodayHandover()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val clockTicker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000L)
        }
    }

    val countdown: StateFlow<WindowCountdownState> = combine(settings, clockTicker) { s, now ->
        BengaluruWasteSchedule.computeWindowCountdown(s, now)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        BengaluruWasteSchedule.computeWindowCountdown(TrackerSettings())
    )

    private val minuteTicker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000L)
        }
    }

    val todayGuidance: StateFlow<TodayWasteGuidance> = combine(settings, minuteTicker) { s, _ ->
        BengaluruWasteSchedule.getTodayGuidance(swapAlternateDay = s.swapAlternateWasteDay)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        BengaluruWasteSchedule.getTodayGuidance()
    )

    private val _systemStatus = MutableStateFlow(SystemReadinessState())
    val systemStatus: StateFlow<SystemReadinessState> = _systemStatus.asStateFlow()

    private val _recordingProgress = MutableStateFlow(JingleRecordingProgress())
    val recordingProgress: StateFlow<JingleRecordingProgress> = _recordingProgress.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val jinglePlayer = JingleAudioPlayer(viewModelScope)
    val playingJingleKey: StateFlow<String?> = jinglePlayer.playingKey

    private val isAppInForeground = MutableStateFlow(true)
    private var manuallyStoppedWindowKey: String? = null
    private var autoStartedByWindow: Boolean = false

    private var simulationJob: Job? = null
    private var recordingJob: Job? = null
    @Volatile
    private var stopRecordingRequested = false

    init {
        refreshSystemReadiness()
        observeForegroundWindowTransitions()
    }

    fun setAppInForeground(inForeground: Boolean) {
        isAppInForeground.value = inForeground
        if (inForeground) {
            NotificationHelper.cancelWindowStartAlarm(app)
            refreshSystemReadiness()
        }
    }

    private fun currentWindowKey(s: TrackerSettings): String =
        "${todayGuidance.value.dateKey}:${s.windowStartMinutes}-${s.windowEndMinutes}"

    private fun observeForegroundWindowTransitions() {
        viewModelScope.launch {
            combine(isAppInForeground, settings, countdown, systemStatus) { fg, s, cd, sys ->
                ForegroundWindowEval(fg, s, cd, sys)
            }.collect { eval ->
                val windowKey = currentWindowKey(eval.settings)
                val currentAudio = audioState.value
                if (!eval.settings.autoScheduleEnabled) {
                    autoStartedByWindow = false
                    return@collect
                }
                if (eval.countdown.isInsideWindow) {
                    if (eval.inForeground &&
                        eval.system.hasMicPermission &&
                        !currentAudio.isListening &&
                        !currentAudio.isSimulating &&
                        !currentAudio.isCalibrating &&
                        manuallyStoppedWindowKey != windowKey
                    ) {
                        autoStartedByWindow = true
                        jinglePlayer.stop()
                        TruckListeningService.startListening(app, fromSchedule = false)
                    }
                } else {
                    if (manuallyStoppedWindowKey == windowKey) {
                        manuallyStoppedWindowKey = null
                    }
                    if (autoStartedByWindow && currentAudio.isListening && !currentAudio.isSimulating) {
                        autoStartedByWindow = false
                        TruckListeningService.stopListening(app)
                    }
                }
            }
        }
    }

    private data class ForegroundWindowEval(
        val inForeground: Boolean,
        val settings: TrackerSettings,
        val countdown: WindowCountdownState,
        val system: SystemReadinessState
    )

    fun refreshSystemReadiness() {
        val ctx = app.applicationContext
        val hasMic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

        _systemStatus.value = SystemReadinessState(
            hasMicPermission = hasMic,
            hasNotificationPermission = hasNotif,
            canScheduleExactAlarms = WindowScheduler.canScheduleExactAlarms(ctx),
            isIgnoringBatteryOptimizations = WindowScheduler.isIgnoringBatteryOptimizations(ctx)
        )
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun startListening() {
        refreshSystemReadiness()
        if (!_systemStatus.value.hasMicPermission) {
            showMessage("Grant microphone permission to start live BBMP radar.")
            return
        }
        manuallyStoppedWindowKey = null
        jinglePlayer.stop()
        stopSimulation()
        TruckListeningService.startListening(app, fromSchedule = false)
    }

    fun togglePlayCommonJingle(jingleId: String) {
        stopSimulation()
        jinglePlayer.toggleCommonJingle(jingleId)
    }

    fun togglePlayCustomJingle(profile: JingleProfileEntity) {
        stopSimulation()
        jinglePlayer.toggleCustomJingle(
            profileId = profile.id,
            audioFilePath = profile.audioFilePath,
            onMissingAudio = {
                showMessage("Audio preview unavailable for \"${profile.name}\". Re-record or re-import to enable playback.")
            }
        )
    }

    fun stopJinglePlayback() {
        jinglePlayer.stop()
    }

    fun stopListening() {
        if (countdown.value.isInsideWindow) {
            manuallyStoppedWindowKey = currentWindowKey(settings.value)
        }
        autoStartedByWindow = false
        stopSimulation()
        TruckListeningService.stopListening(app)
    }

    fun calibrateRoomNoise() {
        refreshSystemReadiness()
        if (!_systemStatus.value.hasMicPermission) {
            showMessage("Microphone permission is needed to calibrate room noise.")
            return
        }
        stopSimulation()
        TruckListeningService.startCalibration(app)
    }

    fun startSimulation() {
        if (simulationJob?.isActive == true) return
        jinglePlayer.stop()
        // Stop live mic service if active so simulation has clean ownership of the visualizer
        if (audioState.value.isListening && !audioState.value.isSimulating) {
            TruckListeningService.stopListening(app)
        }

        simulationJob = viewModelScope.launch(Dispatchers.Default) {
            val simulator = BbmpTruckSimulator()
            val detector = BbmpJingleDetector()
            val currentSettings = settings.value
            val templates = trackerRepo.loadDecodedTemplates(currentSettings.activeJingleId)
            val simSettings = if (currentSettings.detectionMode == DetectionMode.CUSTOM_JINGLE && templates.isEmpty()) {
                currentSettings.copy(detectionMode = DetectionMode.SPECTRAL_PA)
            } else {
                // During Simulate Truck, evaluate with Spectral PA so the synthesized approaching jingle
                // always demonstrates live DSP tracking, proximity escalation, and sustained alert triggering.
                currentSettings.copy(
                    detectionMode = DetectionMode.SPECTRAL_PA,
                    noiseFloorDb = minOf(currentSettings.noiseFloorDb, -50f)
                )
            }

            val hopSize = AudioDspEngine.HOP_SIZE
            val fftSize = AudioDspEngine.FFT_SIZE
            val slidingFrame = ShortArray(fftSize)

            var audioTrack: AudioTrack? = null
            if (currentSettings.simulatorPlayAudio) {
                audioTrack = runCatching {
                    val minBytes = AudioTrack.getMinBufferSize(
                        AudioDspEngine.SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(hopSize * 4)
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(AudioDspEngine.SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(minBytes)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                        .also { it.play() }
                }.getOrNull()
            }

            val simSessionId = AudioMonitorStateHub.beginSession()
            try {
                AudioMonitorStateHub.updateForSession(simSessionId) {
                    it.copy(
                        isListening = true,
                        isSimulating = true,
                        isCalibrating = false,
                        errorMessage = null,
                        simulatorPhaseText = "Starting approaching BBMP truck simulation..."
                    )
                }

                while (isActive && AudioMonitorStateHub.isSessionCurrent(simSessionId)) {
                    val chunk = simulator.nextChunk(hopSize)

                    if (audioTrack != null && settings.value.simulatorPlayAudio) {
                        runCatching {
                            audioTrack.write(chunk.pcm, 0, chunk.pcm.size, AudioTrack.WRITE_NON_BLOCKING)
                        }
                    }

                    System.arraycopy(slidingFrame, hopSize, slidingFrame, 0, hopSize)
                    System.arraycopy(chunk.pcm, 0, slidingFrame, hopSize, hopSize)

                    val liveSettings = settings.value
                    val evalSettings = simSettings.copy(
                        sensitivityThreshold = liveSettings.sensitivityThreshold,
                        sustainedSecondsRequired = liveSettings.sustainedSecondsRequired,
                        wakeAlarmModeEnabled = liveSettings.wakeAlarmModeEnabled
                    )
                    val out = detector.processFrame(slidingFrame, evalSettings, templates)

                    var triggeredId: Long? = null
                    var triggeredTime: Long? = null
                    if (out.triggerAlertNow) {
                        val eventId = trackerRepo.recordDetection(
                            isSimulated = true,
                            mode = DetectionMode.SPECTRAL_PA,
                            peakConfidence = out.confidence,
                            peakDb = out.features.paBandDb,
                            proximity = out.proximity,
                            jingleLabel = "Simulated BBMP Approaching Jingle",
                            swapAlternateWasteDay = liveSettings.swapAlternateWasteDay
                        )
                        triggeredId = eventId
                        triggeredTime = System.currentTimeMillis()
                        NotificationHelper.showArrivalAlert(
                            context = app,
                            eventId = eventId,
                            confidencePercent = (out.confidence * 100f).toInt(),
                            proximity = out.proximity,
                            matchedLabel = "Simulated BBMP Approaching Jingle",
                            wakeAlarmMode = liveSettings.wakeAlarmModeEnabled,
                            isSimulated = true
                        )
                    }

                    AudioMonitorStateHub.updateForSession(simSessionId) { prev ->
                        prev.copy(
                            isListening = true,
                            isSimulating = true,
                            spectrumBands = out.features.visualSpectrum32,
                            waveformSamples = out.features.waveform48,
                            paBandDb = out.features.paBandDb,
                            snrDb = out.snrDb,
                            confidence = out.confidence,
                            sustainedSeconds = out.sustainedSeconds,
                            sustainedTargetSeconds = evalSettings.sustainedSecondsRequired,
                            proximity = out.proximity,
                            matchedLabel = out.matchedLabel,
                            simulatorPhaseText = chunk.phaseLabel,
                            alertActive = prev.alertActive || out.triggerAlertNow,
                            alertEventId = triggeredId ?: prev.alertEventId,
                            alertTimestampMs = triggeredTime ?: prev.alertTimestampMs
                        )
                    }

                    if (chunk.finished) break
                    delay(32L) // Real-time 512 samples @ 16 kHz = 32ms
                }
            } finally {
                runCatching { audioTrack?.stop() }
                runCatching { audioTrack?.release() }
                if (AudioMonitorStateHub.isSessionCurrent(simSessionId)) {
                    AudioMonitorStateHub.resetToIdle(keepAlert = true)
                }
            }
        }
    }

    fun stopSimulation() {
        simulationJob?.cancel()
        simulationJob = null
        if (audioState.value.isSimulating) {
            AudioMonitorStateHub.resetToIdle(keepAlert = true)
        }
    }

    fun markCollected(eventId: Long? = audioState.value.alertEventId) {
        viewModelScope.launch {
            trackerRepo.markCollected(
                eventId = eventId,
                swapAlternateWasteDay = settings.value.swapAlternateWasteDay
            )
            NotificationHelper.cancelArrivalAlert(app)
            AudioMonitorStateHub.update { it.copy(alertActive = false) }
            showMessage("Marked today's waste as handed over!")
        }
    }

    fun toggleSwapAlternateWasteDay() {
        viewModelScope.launch {
            val swapped = settingsRepo.toggleSwapAlternateWasteDay()
            val updated = BengaluruWasteSchedule.getTodayGuidance(swapAlternateDay = swapped)
            showMessage(
                if (updated.isDryWasteDay) "Swapped: Today is now Dry Waste Day"
                else "Swapped: Today is now Wet Waste Day"
            )
        }
    }

    fun dismissAlert() {
        NotificationHelper.cancelArrivalAlert(app)
        AudioMonitorStateHub.update { it.copy(alertActive = false) }
    }

    fun updateWindow(startMinutes: Int, endMinutes: Int) {
        viewModelScope.launch {
            settingsRepo.updateWindow(startMinutes, endMinutes)
            val updated = settingsRepo.getCurrentSettings()
            WindowScheduler.syncSchedule(app, updated)
            showMessage(
                "Active window updated: ${BengaluruWasteSchedule.formatMinutesOfDay(startMinutes)} – ${
                    BengaluruWasteSchedule.formatMinutesOfDay(endMinutes)
                }"
            )
        }
    }

    fun applyPreset(preset: SchedulePreset) {
        updateWindow(preset.startMinutes, preset.endMinutes)
    }

    fun setAutoScheduleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAutoScheduleEnabled(enabled)
            val updated = settingsRepo.getCurrentSettings()
            WindowScheduler.syncSchedule(app, updated)
            showMessage(if (enabled) "Daily auto-schedule armed" else "Auto-schedule paused")
        }
    }

    fun setDetectionMode(mode: DetectionMode) {
        viewModelScope.launch {
            settingsRepo.setDetectionMode(mode)
        }
    }

    fun selectActiveJingle(id: Long?) {
        viewModelScope.launch {
            settingsRepo.setActiveJingleId(id)
            if (id != null) {
                settingsRepo.setDetectionMode(DetectionMode.CUSTOM_JINGLE)
            }
        }
    }

    fun setSensitivityThreshold(threshold: Float) {
        viewModelScope.launch {
            settingsRepo.setSensitivityThreshold(threshold)
        }
    }

    fun setSustainedSecondsRequired(seconds: Int) {
        viewModelScope.launch {
            settingsRepo.setSustainedSecondsRequired(seconds)
        }
    }

    fun setWakeAlarmMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setWakeAlarmModeEnabled(enabled)
            showMessage(
                if (enabled) "Wake / Alarm Mode enabled (bypasses silent mode)"
                else "Standard high-priority alerts enabled"
            )
        }
    }

    fun setSimulatorPlayAudio(playAudio: Boolean) {
        viewModelScope.launch {
            settingsRepo.setSimulatorPlayAudio(playAudio)
        }
    }

    fun startRecordingCustomJingle(name: String, durationSeconds: Int, onCompleted: () -> Unit) {
        refreshSystemReadiness()
        if (!_systemStatus.value.hasMicPermission) {
            showMessage("Grant microphone permission to record your street's jingle.")
            return
        }
        // Pause active mic service & previews during sample recording to avoid audio hardware contention
        jinglePlayer.stop()
        if (audioState.value.isListening) {
            stopListening()
        }
        stopRecordingRequested = false
        recordingJob?.cancel()
        recordingJob = viewModelScope.launch {
            _recordingProgress.value = JingleRecordingProgress(
                isRecording = true,
                elapsedMs = 0L,
                targetMs = durationSeconds * 1000L
            )
            val result = CustomJingleRecorder.recordSample(
                durationSeconds = durationSeconds,
                shouldStopEarly = { stopRecordingRequested },
                onProgress = { prog -> _recordingProgress.value = prog }
            )
            _recordingProgress.value = JingleRecordingProgress(isRecording = false)
            result.onSuccess { capture ->
                val fp = capture.fingerprint
                val audioPath = JingleAudioPlayer.savePcmFile(app, capture.pcmSamples)
                val newId = trackerRepo.saveJingleProfile(
                    name = name,
                    sourceType = "RECORDED",
                    durationMs = fp.durationMs,
                    frames = fp.frames,
                    avgPaDb = fp.avgPaDb,
                    audioFilePath = audioPath
                )
                settingsRepo.setActiveJingleId(newId)
                settingsRepo.setDetectionMode(DetectionMode.CUSTOM_JINGLE)
                showMessage("Saved \"$name\" (${fp.frames.size} MFCC frames) & activated Custom Match!")
                onCompleted()
            }.onFailure { err ->
                showMessage(err.localizedMessage ?: "Could not save jingle recording.")
            }
        }
    }

    fun stopRecordingEarly() {
        stopRecordingRequested = true
    }

    fun cancelRecording() {
        stopRecordingRequested = true
        recordingJob?.cancel()
        _recordingProgress.value = JingleRecordingProgress(isRecording = false)
    }

    fun importAudioJingle(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val decoded = AudioFileImporter.decodeAudioUriTo16kMono(app, uri)
            decoded.onSuccess { clip ->
                val fp = BbmpJingleDetector.extractFingerprintFromPcm(clip.pcm16kMono)
                if (fp.frames.size < 10) {
                    showMessage("Imported audio was too short to fingerprint.")
                    return@onSuccess
                }
                val audioPath = JingleAudioPlayer.savePcmFile(app, clip.pcm16kMono)
                val newId = trackerRepo.saveJingleProfile(
                    name = clip.displayName,
                    sourceType = "IMPORTED",
                    durationMs = fp.durationMs,
                    frames = fp.frames,
                    avgPaDb = fp.avgPaDb,
                    audioFilePath = audioPath
                )
                settingsRepo.setActiveJingleId(newId)
                settingsRepo.setDetectionMode(DetectionMode.CUSTOM_JINGLE)
                showMessage("Imported \"${clip.displayName}\" (${fp.frames.size} MFCC frames)!")
            }.onFailure { err ->
                showMessage("Import failed: ${err.localizedMessage ?: "Unsupported audio format"}")
            }
        }
    }

    fun deleteJingle(profile: JingleProfileEntity) {
        viewModelScope.launch {
            if (jinglePlayer.playingKey.value == JingleAudioPlayer.customKey(profile.id)) {
                jinglePlayer.stop()
            }
            JingleAudioPlayer.deletePcmFile(profile.audioFilePath)
            trackerRepo.deleteJingleProfile(profile.id)
            if (settings.value.activeJingleId == profile.id) {
                settingsRepo.setActiveJingleId(null)
            }
            showMessage("Deleted \"${profile.name}\"")
        }
    }

    fun deleteHistoryEvent(id: Long) {
        viewModelScope.launch {
            trackerRepo.deleteEvent(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            trackerRepo.clearHistory()
            showMessage("Pickup history cleared")
        }
    }

    override fun onCleared() {
        jinglePlayer.stop()
        stopSimulation()
        recordingJob?.cancel()
        super.onCleared()
    }
}
