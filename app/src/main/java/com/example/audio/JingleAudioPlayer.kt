package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Plays offline audio previews for:
 * 1. Common Bengaluru BBMP PA jingles (synthesized with distinct horn-loudspeaker melodies & cadences)
 * 2. Saved custom recorded/imported street jingles (raw 16 kHz mono 16-bit PCM stored in app filesDir)
 */
class JingleAudioPlayer(private val scope: CoroutineScope) {

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    private var playbackJob: Job? = null

    fun toggleCommonJingle(jingleId: String) {
        val key = commonKey(jingleId)
        if (_playingKey.value == key) {
            stop()
            return
        }
        stop()
        val pcm = synthesizeCommonJinglePcm(jingleId)
        startPcmPlayback(key, pcm)
    }

    fun toggleCustomJingle(profileId: Long, audioFilePath: String?, onMissingAudio: () -> Unit) {
        val key = customKey(profileId)
        if (_playingKey.value == key) {
            stop()
            return
        }
        stop()
        if (audioFilePath.isNullOrBlank()) {
            onMissingAudio()
            return
        }
        val file = File(audioFilePath)
        if (!file.exists() || file.length() < 64L) {
            onMissingAudio()
            return
        }

        playbackJob = scope.launch(Dispatchers.IO) {
            val pcm = readPcmFile(file)
            if (pcm.isEmpty()) {
                onMissingAudio()
                return@launch
            }
            playPcmBlocking(key, pcm)
        }
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        _playingKey.value = null
    }

    private fun startPcmPlayback(key: String, pcm: ShortArray) {
        playbackJob = scope.launch(Dispatchers.Default) {
            playPcmBlocking(key, pcm)
        }
    }

    private fun playPcmBlocking(key: String, pcm: ShortArray) {
        _playingKey.value = key
        val sampleRate = AudioDspEngine.SAMPLE_RATE
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = runCatching {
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
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        if (track == null) {
            _playingKey.value = null
            return
        }

        try {
            track.play()
            val chunkSize = 1024
            var offset = 0
            while (scope.isActive && _playingKey.value == key && offset < pcm.size) {
                val len = minOf(chunkSize, pcm.size - offset)
                val written = track.write(pcm, offset, len)
                if (written <= 0) break
                offset += written
            }
        } finally {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
            if (_playingKey.value == key) {
                _playingKey.value = null
            }
        }
    }

    companion object {
        fun commonKey(jingleId: String): String = "common:$jingleId"
        fun customKey(profileId: Long): String = "custom:$profileId"

        fun savePcmFile(context: Context, pcm: ShortArray): String? {
            return runCatching {
                val dir = File(context.filesDir, "jingles").apply { mkdirs() }
                val file = File(dir, "jingle_${System.currentTimeMillis()}.pcm")
                val bytes = ByteArray(pcm.size * 2)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm)
                file.writeBytes(bytes)
                file.absolutePath
            }.getOrNull()
        }

        fun deletePcmFile(path: String?) {
            if (path.isNullOrBlank()) return
            runCatching { File(path).delete() }
        }

        private fun readPcmFile(file: File): ShortArray {
            return runCatching {
                val bytes = file.readBytes()
                val count = bytes.size / 2
                val out = ShortArray(count)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
                out
            }.getOrDefault(ShortArray(0))
        }

        /**
         * Generates a crisp ~6-second horn-PA preview melody tailored to each of the
         * five well-known Bengaluru BBMP collection truck jingles/announcements.
         */
        fun synthesizeCommonJinglePcm(jingleId: String): ShortArray {
            val sr = AudioDspEngine.SAMPLE_RATE
            val (notesHz, noteSec, vibratoHz, hornDrive) = when (jingleId) {
                "banni_banni" -> MelodicSpec(
                    // Upbeat major hook (126 BPM)
                    notesHz = floatArrayOf(
                        523.25f, 587.33f, 659.25f, 783.99f, 783.99f, 659.25f, 783.99f, 880.00f,
                        783.99f, 659.25f, 587.33f, 659.25f, 523.25f, 587.33f, 659.25f, 523.25f,
                        523.25f, 659.25f, 783.99f, 880.00f, 1046.50f, 880.00f, 783.99f, 659.25f
                    ),
                    noteSec = 0.23f,
                    vibratoHz = 5.4f,
                    hornDrive = 1.45
                )
                "kasa_hasiye" -> MelodicSpec(
                    // Bouncy rhythmic segregation chorus
                    notesHz = floatArrayOf(
                        440.00f, 493.88f, 554.37f, 659.25f, 554.37f, 493.88f, 440.00f, 0f,
                        554.37f, 659.25f, 739.99f, 659.25f, 554.37f, 493.88f, 554.37f, 0f,
                        440.00f, 554.37f, 659.25f, 880.00f, 739.99f, 659.25f, 554.37f, 440.00f
                    ),
                    noteSec = 0.25f,
                    vibratoHz = 4.6f,
                    hornDrive = 1.35
                )
                "bandevu_mani" -> MelodicSpec(
                    // Traditional folk pentatonic cadence
                    notesHz = floatArrayOf(
                        392.00f, 440.00f, 493.88f, 587.33f, 659.25f, 587.33f, 493.88f, 440.00f,
                        493.88f, 587.33f, 659.25f, 783.99f, 659.25f, 587.33f, 493.88f, 392.00f,
                        440.00f, 493.88f, 587.33f, 493.88f, 440.00f, 392.00f
                    ),
                    noteSec = 0.27f,
                    vibratoHz = 5.8f,
                    hornDrive = 1.30
                )
                "gaadi_wala" -> MelodicSpec(
                    // Energetic march-style vocal rhythm
                    notesHz = floatArrayOf(
                        587.33f, 587.33f, 659.25f, 739.99f, 587.33f, 0f, 739.99f, 880.00f,
                        783.99f, 739.99f, 659.25f, 587.33f, 659.25f, 659.25f, 739.99f, 659.25f,
                        587.33f, 587.33f, 739.99f, 880.00f, 987.77f, 880.00f, 739.99f, 587.33f
                    ),
                    noteSec = 0.22f,
                    vibratoHz = 4.8f,
                    hornDrive = 1.60
                )
                else -> MelodicSpec(
                    // BBMP Swachhata announcement 3-chime + megaphone cadence
                    notesHz = floatArrayOf(
                        523.25f, 659.25f, 783.99f, 1046.50f, 0f, 0f,
                        659.25f, 659.25f, 587.33f, 659.25f, 783.99f, 0f,
                        523.25f, 659.25f, 783.99f, 1046.50f, 0f, 783.99f, 659.25f, 523.25f
                    ),
                    noteSec = 0.28f,
                    vibratoHz = 3.2f,
                    hornDrive = 1.50
                )
            }

            val samplesPerNote = (sr * noteSec).toInt().coerceAtLeast(1)
            val totalSamples = samplesPerNote * notesHz.size
            val out = ShortArray(totalSamples)
            var p1 = 0.0
            var p2 = 0.0
            var p3 = 0.0
            var vibPhase = 0.0

            for (n in notesHz.indices) {
                val freq = notesHz[n]
                val baseIdx = n * samplesPerNote
                for (i in 0 until samplesPerNote) {
                    if (freq <= 0f) {
                        out[baseIdx + i] = 0
                        continue
                    }
                    val frac = i.toFloat() / samplesPerNote.toFloat()
                    val env = when {
                        frac < 0.08f -> frac / 0.08f
                        frac > 0.80f -> (1f - frac) / 0.20f
                        else -> 1f
                    }.coerceIn(0f, 1f)

                    val vib = 1.0 + 0.007 * sin(vibPhase)
                    val f1 = freq * vib
                    p1 += 2.0 * PI * f1 / sr
                    p2 += 2.0 * PI * (f1 * 2.0) / sr
                    p3 += 2.0 * PI * (f1 * 3.0) / sr
                    vibPhase += 2.0 * PI * vibratoHz / sr

                    val raw = (0.58 * sin(p1) + 0.28 * sin(p2) + 0.14 * sin(p3)) * env
                    val shaped = tanh(raw * hornDrive) * 0.48
                    out[baseIdx + i] = (shaped * 32767.0).toInt().toShort()
                }
            }
            return out
        }

        private data class MelodicSpec(
            val notesHz: FloatArray,
            val noteSec: Float,
            val vibratoHz: Float,
            val hornDrive: Double
        )
    }
}
