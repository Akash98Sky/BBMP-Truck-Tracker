package com.example.service

import com.example.domain.model.AudioAnalysisSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-wide reactive bridge between [TruckListeningService], [AlertActionReceiver],
 * and the Compose ViewModel layer so live spectrum/proximity/alert state survives
 * Activity recreation and backgrounding cleanly.
 *
 * Uses an atomic [sessionId] generation counter so any in-flight DSP frame from an
 * already-stopped audio loop or simulation can never overwrite an idle state back to
 * `isListening = true`.
 */
object AudioMonitorStateHub {
    private val _state = MutableStateFlow(AudioAnalysisSnapshot())
    val state: StateFlow<AudioAnalysisSnapshot> = _state.asStateFlow()

    private val currentSessionId = AtomicLong(0L)

    /** Begins a new active monitoring/simulation/calibration session and returns its token. */
    fun beginSession(): Long = currentSessionId.incrementAndGet()

    /** Invalidates the active session immediately so stale worker frames are ignored. */
    fun invalidateActiveSession() {
        currentSessionId.incrementAndGet()
    }

    fun isSessionCurrent(sessionId: Long): Boolean = currentSessionId.get() == sessionId

    /** Updates state only if [sessionId] is still the active session. */
    fun updateForSession(
        sessionId: Long,
        transform: (AudioAnalysisSnapshot) -> AudioAnalysisSnapshot
    ): Boolean {
        if (currentSessionId.get() != sessionId) return false
        _state.update { current ->
            if (currentSessionId.get() == sessionId) transform(current) else current
        }
        return currentSessionId.get() == sessionId
    }

    fun update(transform: (AudioAnalysisSnapshot) -> AudioAnalysisSnapshot) {
        _state.update(transform)
    }

    fun resetToIdleIfSession(sessionId: Long, keepAlert: Boolean = false) {
        if (sessionId <= 0L) return
        if (currentSessionId.compareAndSet(sessionId, sessionId + 1L)) {
            _state.update { current ->
                if (keepAlert) {
                    AudioAnalysisSnapshot(
                        alertActive = current.alertActive,
                        alertEventId = current.alertEventId,
                        alertTimestampMs = current.alertTimestampMs,
                        matchedLabel = if (current.alertActive) current.matchedLabel else "Ready to listen"
                    )
                } else {
                    AudioAnalysisSnapshot(matchedLabel = "Ready to listen")
                }
            }
        }
    }

    fun resetToIdle(keepAlert: Boolean = false) {
        invalidateActiveSession()
        _state.update { current ->
            if (keepAlert) {
                AudioAnalysisSnapshot(
                    alertActive = current.alertActive,
                    alertEventId = current.alertEventId,
                    alertTimestampMs = current.alertTimestampMs,
                    matchedLabel = if (current.alertActive) current.matchedLabel else "Ready to listen"
                )
            } else {
                AudioAnalysisSnapshot(matchedLabel = "Ready to listen")
            }
        }
    }
}
