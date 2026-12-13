package com.example.audio

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

data class SimulatedAudioChunk(
    val pcm: ShortArray,
    val phaseLabel: String,
    val progress: Float,
    val finished: Boolean
)

/**
 * Synthesizes an approaching Bengaluru BBMP loudspeaker jingle (16 kHz PCM 16-bit)
 * with realistic horn-speaker harmonic resonance inside 300–3,400 Hz, an upbeat
 * South-Indian civic melody inspired by Bengaluru morning collection trucks, and a
 * smooth distance envelope (Distant -> Approaching -> At Your Gate -> Passing).
 *
 * Output is piped directly into [BbmpJingleDetector] and optionally played through [android.media.AudioTrack].
 */
class BbmpTruckSimulator(
    private val sampleRate: Int = AudioDspEngine.SAMPLE_RATE,
    private val totalDurationSec: Float = 16f
) {
    // Upbeat 16-step melody (Hz) in bright major-pentatonic civic jingle register (520 Hz – 1,046 Hz)
    // Produces harmonics squarely in the 300–3,400 Hz horn PA speaker passband.
    private val melodyHz = floatArrayOf(
        523.25f, 587.33f, 659.25f, 783.99f,
        659.25f, 783.99f, 880.00f, 783.99f,
        659.25f, 587.33f, 659.25f, 523.25f,
        587.33f, 659.25f, 783.99f, 1046.50f
    )
    private val noteDurationSec = 0.24f // ~125 BPM energetic street jingle cadence

    private var sampleIndex: Long = 0L
    private var phase1 = 0.0
    private var phase2 = 0.0
    private var phase3 = 0.0
    private var hornModPhase = 0.0
    private val random = Random(42)

    fun reset() {
        sampleIndex = 0L
        phase1 = 0.0
        phase2 = 0.0
        phase3 = 0.0
        hornModPhase = 0.0
    }

    fun nextChunk(numSamples: Int = AudioDspEngine.HOP_SIZE): SimulatedAudioChunk {
        val pcm = ShortArray(numSamples)
        val totalSamples = (totalDurationSec * sampleRate).toLong()

        for (i in 0 until numSamples) {
            val t = sampleIndex.toFloat() / sampleRate.toFloat()
            val progress = (t / totalDurationSec).coerceIn(0f, 1f)

            // Smooth spatial approach gain envelope (from distant -44 dBFS to at-your-gate -14 dBFS)
            val approachGain = when {
                t < 1.2f -> 0.015f + (t / 1.2f) * 0.025f
                t < 4.5f -> 0.04f + ((t - 1.2f) / 3.3f) * 0.12f   // Distant
                t < 9.5f -> 0.16f + ((t - 4.5f) / 5.0f) * 0.34f   // Approaching
                t < 13.5f -> 0.50f + ((t - 9.5f) / 4.0f) * 0.16f  // At Your Gate
                else -> (0.66f * (1f - (t - 13.5f) / (totalDurationSec - 13.5f))).coerceAtLeast(0.02f)
            }

            // Melody note selection with rhythmic envelope
            val notePos = t / noteDurationSec
            val noteIdx = notePos.toInt() % melodyHz.size
            val noteFrac = notePos - notePos.toInt()
            val baseFreq = melodyHz[noteIdx]

            // Subtle Doppler pitch warmth + vibrato
            val vibrato = 1.0 + 0.008 * sin(hornModPhase)
            val f1 = baseFreq * vibrato
            val f2 = f1 * 2.0 // 2nd harmonic (~1,050–2,100 Hz)
            val f3 = f1 * 3.0 // 3rd harmonic (~1,570–3,140 Hz)

            phase1 += 2.0 * PI * f1 / sampleRate
            phase2 += 2.0 * PI * f2 / sampleRate
            phase3 += 2.0 * PI * f3 / sampleRate
            hornModPhase += 2.0 * PI * 5.2 / sampleRate

            // Percussive syllable envelope (short attack, clear release between beats)
            val noteEnv = when {
                noteFrac < 0.08f -> noteFrac / 0.08f
                noteFrac > 0.82f -> (1f - noteFrac) / 0.18f
                else -> 1f
            }.coerceIn(0.15f, 1f)

            // Horn loudspeaker timbre (rich midrange harmonics, soft saturation)
            val tone = (0.58 * sin(phase1) + 0.28 * sin(phase2) + 0.14 * sin(phase3)) * noteEnv
            val hornShaped = kotlin.math.tanh(tone * 1.45)

            // Light morning ambient street noise floor (~ -58 dBFS)
            val ambientNoise = (random.nextDouble() * 2.0 - 1.0) * 0.0018

            val mixed = (hornShaped * approachGain + ambientNoise).coerceIn(-0.95, 0.95)
            pcm[i] = (mixed * 32767.0).toInt().toShort()
            sampleIndex++
        }

        val elapsedSec = sampleIndex.toFloat() / sampleRate.toFloat()
        val progress = (elapsedSec / totalDurationSec).coerceIn(0f, 1f)
        val phaseLabel = when {
            elapsedSec < 4.5f -> "Simulating: Distant truck turning onto lane..."
            elapsedSec < 9.5f -> "Simulating: BBMP truck approaching your street..."
            elapsedSec < 13.5f -> "Simulating: BBMP truck right at your gate!"
            else -> "Simulating: Truck moving down the road..."
        }

        return SimulatedAudioChunk(
            pcm = pcm,
            phaseLabel = phaseLabel,
            progress = progress,
            finished = sampleIndex >= totalSamples
        )
    }
}
