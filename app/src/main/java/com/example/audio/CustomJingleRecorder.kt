package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

data class JingleRecordingProgress(
    val isRecording: Boolean = false,
    val elapsedMs: Long = 0L,
    val targetMs: Long = 8_000L,
    val liveLevel: Float = 0f,
    val waveform: List<Float> = List(32) { 0f }
) {
    val progress: Float
        get() = (elapsedMs.toFloat() / targetMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
}

data class RecordedJingleCapture(
    val fingerprint: ExtractedJingleFingerprint,
    val pcmSamples: ShortArray
)

/**
 * Records a 5–10 second sample of the street's BBMP loudspeaker song via AudioRecord
 * and extracts its MFCC fingerprint for offline template matching.
 */
object CustomJingleRecorder {

    @SuppressLint("MissingPermission")
    suspend fun recordSample(
        durationSeconds: Int = 8,
        shouldStopEarly: () -> Boolean,
        onProgress: (JingleRecordingProgress) -> Unit
    ): Result<RecordedJingleCapture> = withContext(Dispatchers.IO) {
        runCatching {
            val sampleRate = AudioDspEngine.SAMPLE_RATE
            val targetMs = (durationSeconds.coerceIn(5, 10)) * 1000L
            val targetSamples = sampleRate * durationSeconds.coerceIn(5, 10)
            val minBufBytes = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(AudioDspEngine.FFT_SIZE * 4)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufBytes * 2
            )
            require(recorder.state == AudioRecord.STATE_INITIALIZED) {
                "Unable to initialize microphone for jingle recording."
            }

            val captured = ShortArray(targetSamples)
            var offset = 0
            val chunk = ShortArray(AudioDspEngine.HOP_SIZE)

            try {
                recorder.startRecording()
                while (currentCoroutineContext().isActive && offset < targetSamples && !shouldStopEarly()) {
                    val toRead = min(chunk.size, targetSamples - offset)
                    val read = recorder.read(chunk, 0, toRead)
                    if (read > 0) {
                        System.arraycopy(chunk, 0, captured, offset, read)
                        offset += read

                        var peak = 0
                        for (i in 0 until read) {
                            val v = abs(chunk[i].toInt())
                            if (v > peak) peak = v
                        }
                        val level = (peak / 32768f).coerceIn(0f, 1f)
                        val step = (read / 32).coerceAtLeast(1)
                        val wave = List(32) { idx ->
                            val p = min(idx * step, read - 1)
                            (chunk[p] / 32768f).coerceIn(-1f, 1f)
                        }
                        val elapsedMs = (offset.toLong() * 1000L) / sampleRate
                        onProgress(
                            JingleRecordingProgress(
                                isRecording = true,
                                elapsedMs = elapsedMs,
                                targetMs = targetMs,
                                liveLevel = level,
                                waveform = wave
                            )
                        )
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }

            require(offset >= sampleRate * 2) {
                "Recording too short. Capture at least 2 seconds of the BBMP jingle."
            }

            val trimmed = captured.copyOf(offset)
            val fp = BbmpJingleDetector.extractFingerprintFromPcm(trimmed)
            require(fp.frames.size >= 12) {
                "Could not extract enough audio frames from recording."
            }
            RecordedJingleCapture(fingerprint = fp, pcmSamples = trimmed)
        }
    }
}
