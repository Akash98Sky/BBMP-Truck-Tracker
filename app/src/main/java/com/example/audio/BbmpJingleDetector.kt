package com.example.audio

import com.example.data.repository.DecodedJingleTemplate
import com.example.domain.model.DetectionMode
import com.example.domain.model.TrackerSettings
import com.example.domain.model.TruckProximity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class DetectionFrameOutput(
    val features: FrameFeatures,
    val snrDb: Float,
    val confidence: Float,
    val sustainedSeconds: Float,
    val proximity: TruckProximity,
    val matchedLabel: String,
    val triggerAlertNow: Boolean
)

data class ExtractedJingleFingerprint(
    val frames: List<FloatArray>,
    val durationMs: Long,
    val avgPaDb: Float
)

/**
 * Dual-mode offline BBMP truck jingle detector:
 * 1. Spectral & Cadence PA Detector: Analyzes 300–3,400 Hz horn-loudspeaker band energy above
 *    calibrated noise floor, harmonic/melodic tonality, pitch variation (rejects steady car horns
 *    and fans), and rhythmic spectral-flux cadence typical of BBMP loudspeaker songs.
 * 2. Custom Jingle Template Matcher: Compares live MFCC frame sequence against recorded/imported
 *    custom street jingle fingerprints using sliding-window cosine similarity.
 *
 * Requires sustained detection (configurable 3+ seconds) above the user's sensitivity threshold
 * before firing an alert.
 */
class BbmpJingleDetector(
    private val dsp: AudioDspEngine = AudioDspEngine()
) {
    private val frameDurationSec = AudioDspEngine.HOP_SIZE.toFloat() / AudioDspEngine.SAMPLE_RATE.toFloat() // 0.032s

    // Rolling 2-second cadence/melody history (64 frames @ 31.25 fps)
    private val historySize = 64
    private val freqHistory = FloatArray(historySize)
    private val fluxHistory = FloatArray(historySize)
    private val tonalityHistory = FloatArray(historySize)
    private val snrHistory = FloatArray(historySize)
    private var historyIndex = 0
    private var historyCount = 0

    // Rolling live MFCC ring buffer downsampled by 3x (~10.4 frames/sec, max 96 frames ~= 9.2s)
    private val liveMfccRing = ArrayDeque<FloatArray>(100)
    private var mfccDownsampleCounter = 0
    private val mfccAccumulator = FloatArray(AudioDspEngine.NUM_MFCC)

    private var smoothedConfidence = 0f
    private var smoothedSnr = 0f
    private var sustainedSeconds = 0f
    private var cooldownSeconds = 0f
    private var alertLatchActive = false

    fun reset() {
        dsp.reset()
        freqHistory.fill(0f)
        fluxHistory.fill(0f)
        tonalityHistory.fill(0f)
        snrHistory.fill(0f)
        historyIndex = 0
        historyCount = 0
        liveMfccRing.clear()
        mfccDownsampleCounter = 0
        mfccAccumulator.fill(0f)
        smoothedConfidence = 0f
        smoothedSnr = 0f
        sustainedSeconds = 0f
        cooldownSeconds = 0f
        alertLatchActive = false
    }

    fun clearAlertLatch() {
        alertLatchActive = false
        sustainedSeconds = 0f
        cooldownSeconds = 4f
    }

    fun processFrame(
        pcmFrame: ShortArray,
        settings: TrackerSettings,
        templates: List<DecodedJingleTemplate>
    ): DetectionFrameOutput {
        val features = dsp.analyzeFrame(pcmFrame)
        val rawSnr = (features.paBandDb - settings.noiseFloorDb).coerceIn(-10f, 55f)
        smoothedSnr = smoothedSnr * 0.80f + rawSnr * 0.20f

        // Record into cadence ring buffer
        freqHistory[historyIndex] = features.dominantFreqHz
        fluxHistory[historyIndex] = features.spectralFlux
        tonalityHistory[historyIndex] = features.harmonicTonality
        snrHistory[historyIndex] = rawSnr
        historyIndex = (historyIndex + 1) % historySize
        if (historyCount < historySize) historyCount++

        // Accumulate 3 frames into ~10.4 fps MFCC vector for template matching
        for (i in mfccAccumulator.indices) {
            mfccAccumulator[i] += features.mfcc[i]
        }
        mfccDownsampleCounter++
        if (mfccDownsampleCounter >= 3) {
            val averaged = FloatArray(AudioDspEngine.NUM_MFCC) { i -> mfccAccumulator[i] / 3f }
            normalizeInPlace(averaged)
            if (liveMfccRing.size >= 96) liveMfccRing.removeFirst()
            liveMfccRing.addLast(averaged)
            mfccAccumulator.fill(0f)
            mfccDownsampleCounter = 0
        }

        // Compute spectral PA confidence
        val spectralConfidence = computeSpectralPaConfidence(features, rawSnr)

        // Compute mode-specific confidence & matched label
        val (instantConfidence, label) = when {
            settings.detectionMode == DetectionMode.CUSTOM_JINGLE && templates.isNotEmpty() -> {
                val (bestSim, bestName) = computeBestTemplateMatch(templates, rawSnr)
                // Combine template cosine similarity with PA band presence
                val snrGate = ((rawSnr - 3f) / 10f).coerceIn(0f, 1f)
                val combined = (bestSim * 0.80f + spectralConfidence * 0.20f) * snrGate
                combined to if (bestSim >= 0.55f) "Matched: $bestName" else "Scanning for: $bestName"
            }
            settings.detectionMode == DetectionMode.CUSTOM_JINGLE -> {
                spectralConfidence to "No custom jingle saved (using Spectral PA)"
            }
            else -> {
                val desc = when {
                    spectralConfidence >= settings.sensitivityThreshold ->
                        "BBMP PA Jingle Cadence (300–3,400 Hz)"
                    spectralConfidence >= 0.35f ->
                        "Possible distant loudspeaker melody"
                    else ->
                        "Monitoring 300–3,400 Hz PA band"
                }
                spectralConfidence to desc
            }
        }

        // Smooth confidence with quick attack, slightly gentler release
        val alpha = if (instantConfidence > smoothedConfidence) 0.24f else 0.14f
        smoothedConfidence = (smoothedConfidence * (1f - alpha) + instantConfidence * alpha)
            .coerceIn(0f, 1f)

        if (cooldownSeconds > 0f) {
            cooldownSeconds = max(0f, cooldownSeconds - frameDurationSec)
        }

        // Sustained detection gate (rejects brief car horns / doorbells)
        if (smoothedConfidence >= settings.sensitivityThreshold) {
            sustainedSeconds += frameDurationSec
        } else {
            // Decay gently so brief 0.2s pauses between musical phrases don't reset progress
            sustainedSeconds = max(0f, sustainedSeconds - frameDurationSec * 1.4f)
        }

        val targetSec = settings.sustainedSecondsRequired.coerceAtLeast(2).toFloat()
        var triggerNow = false
        if (sustainedSeconds >= targetSec && !alertLatchActive && cooldownSeconds <= 0f) {
            alertLatchActive = true
            triggerNow = true
        }

        // Reset latch once signal clearly disappears for a while
        if (alertLatchActive && smoothedConfidence < settings.sensitivityThreshold * 0.45f && sustainedSeconds <= 0f) {
            alertLatchActive = false
        }

        val proximity = estimateProximity(smoothedSnr, smoothedConfidence)

        return DetectionFrameOutput(
            features = features,
            snrDb = smoothedSnr,
            confidence = smoothedConfidence,
            sustainedSeconds = min(sustainedSeconds, targetSec),
            proximity = proximity,
            matchedLabel = label,
            triggerAlertNow = triggerNow
        )
    }

    private fun computeSpectralPaConfidence(features: FrameFeatures, rawSnr: Float): Float {
        // 1. Signal-to-noise ratio above calibrated room floor in 300–3,400 Hz
        val snrScore = ((rawSnr - 4f) / 18f).coerceIn(0f, 1f)
        if (snrScore <= 0.02f) return 0f

        // 2. Horn loudspeaker bandpass concentration (300–3,400 Hz dominates)
        val bandScore = ((features.paBandConcentration - 0.35f) / 0.45f).coerceIn(0f, 1f)

        // 3. Harmonic / melodic tonality over recent rolling window
        val n = historyCount.coerceAtLeast(1)
        var tonalitySum = 0f
        var fluxSum = 0f
        var activeCount = 0
        var pitchChanges = 0
        var prevFreq = -1f
        for (i in 0 until n) {
            tonalitySum += tonalityHistory[i]
            fluxSum += fluxHistory[i]
            if (snrHistory[i] > 5f) activeCount++
            val f = freqHistory[i]
            if (prevFreq > 0f && abs(f - prevFreq) > 35f) {
                pitchChanges++
            }
            prevFreq = f
        }
        val avgTonality = (tonalitySum / n).coerceIn(0f, 1f)
        val continuity = (activeCount.toFloat() / n.toFloat()).coerceIn(0f, 1f)

        // 4. Melodic pitch movement & rhythmic cadence (rejects flat single-tone horns / AC hum)
        val avgFlux = (fluxSum / n)
        val cadenceFluxScore = when {
            avgFlux < 0.04f -> avgFlux / 0.04f * 0.3f
            avgFlux in 0.04f..0.75f -> 0.55f + ((avgFlux - 0.04f) / 0.40f).coerceIn(0f, 0.45f)
            else -> 0.80f
        }.coerceIn(0f, 1f)

        val pitchChangeRatio = (pitchChanges.toFloat() / max(1, n - 1).toFloat())
        val melodyScore = ((pitchChangeRatio - 0.04f) / 0.22f).coerceIn(0.15f, 1f)
        val cadenceScore = (cadenceFluxScore * 0.55f + melodyScore * 0.45f) * continuity

        // Weighted fusion
        val raw = snrScore * (0.34f + 0.24f * bandScore + 0.22f * avgTonality + 0.20f * cadenceScore)
        return raw.coerceIn(0f, 1f)
    }

    private fun computeBestTemplateMatch(
        templates: List<DecodedJingleTemplate>,
        rawSnr: Float
    ): Pair<Float, String> {
        if (rawSnr < 3f || liveMfccRing.size < 8) {
            return 0f to (templates.firstOrNull()?.name ?: "Custom Jingle")
        }
        val liveList = liveMfccRing.toList()
        var bestScore = 0f
        var bestName = templates.first().name

        for (template in templates) {
            val sim = slidingWindowCosineSimilarity(liveList, template.frames)
            if (sim > bestScore) {
                bestScore = sim
                bestName = template.name
            }
        }
        return bestScore to bestName
    }

    private fun estimateProximity(snrDb: Float, confidence: Float): TruckProximity {
        if (confidence < 0.22f || snrDb < 5f) return TruckProximity.QUIET
        return when {
            snrDb >= 24f -> TruckProximity.AT_YOUR_GATE
            snrDb >= 14f -> TruckProximity.APPROACHING
            else -> TruckProximity.DISTANT
        }
    }

    companion object {
        /**
         * Sliding-window subsequence cosine similarity between live MFCC frames and a stored
         * custom jingle template. Supports partial-overlap matching so detection begins as soon
         * as 1.5–2 seconds of the song align anywhere inside the recorded 5–10s sample.
         */
        fun slidingWindowCosineSimilarity(
            liveFrames: List<FloatArray>,
            templateFrames: List<FloatArray>
        ): Float {
            if (liveFrames.isEmpty() || templateFrames.isEmpty()) return 0f

            // Compare the most recent window (up to 32 frames ~= 3.1 seconds) against every offset in template
            val windowLen = min(min(liveFrames.size, templateFrames.size), 32)
            if (windowLen < 6) return 0f

            val liveTailStart = liveFrames.size - windowLen
            val maxTemplateOffset = (templateFrames.size - windowLen).coerceAtLeast(0)
            val stride = if (maxTemplateOffset > 30) 2 else 1

            var bestMeanCosine = -1f
            var offset = 0
            while (offset <= maxTemplateOffset) {
                var sum = 0f
                for (k in 0 until windowLen) {
                    val liveVec = liveFrames[liveTailStart + k]
                    // Small +/- 1 frame tolerance for tempo drift
                    val centerIdx = offset + k
                    var localBest = AudioDspEngine.cosineSimilarity(liveVec, templateFrames[centerIdx])
                    if (centerIdx + 1 < templateFrames.size) {
                        localBest = max(localBest, AudioDspEngine.cosineSimilarity(liveVec, templateFrames[centerIdx + 1]))
                    }
                    sum += localBest
                }
                val mean = sum / windowLen
                if (mean > bestMeanCosine) {
                    bestMeanCosine = mean
                }
                offset += stride
            }

            // Map cosine similarity (~0.45 noise baseline .. 0.92 strong match) -> 0..1 confidence
            return ((bestMeanCosine - 0.42f) / 0.46f).coerceIn(0f, 1f)
        }

        /**
         * Extracts a compact ~10.4 fps MFCC fingerprint from a 16 kHz mono PCM clip
         * (used for both mic recording and imported audio files).
         */
        fun extractFingerprintFromPcm(pcmSamples: ShortArray): ExtractedJingleFingerprint {
            val localDsp = AudioDspEngine()
            val hop = AudioDspEngine.HOP_SIZE
            val fft = AudioDspEngine.FFT_SIZE
            if (pcmSamples.size < fft) {
                return ExtractedJingleFingerprint(emptyList(), 0L, -70f)
            }

            val window = ShortArray(fft)
            val outFrames = mutableListOf<FloatArray>()
            val accum = FloatArray(AudioDspEngine.NUM_MFCC)
            var accumCount = 0
            var dbSum = 0f
            var frameCounter = 0

            var pos = 0
            while (pos + fft <= pcmSamples.size) {
                System.arraycopy(pcmSamples, pos, window, 0, fft)
                val feat = localDsp.analyzeFrame(window)
                dbSum += feat.paBandDb
                frameCounter++

                for (i in accum.indices) {
                    accum[i] += feat.mfcc[i]
                }
                accumCount++
                if (accumCount >= 3) {
                    val avg = FloatArray(AudioDspEngine.NUM_MFCC) { i -> accum[i] / 3f }
                    normalizeInPlace(avg)
                    outFrames.add(avg)
                    accum.fill(0f)
                    accumCount = 0
                }
                pos += hop
            }

            val durationMs = (pcmSamples.size.toLong() * 1000L) / AudioDspEngine.SAMPLE_RATE
            val avgDb = if (frameCounter > 0) dbSum / frameCounter else -70f
            return ExtractedJingleFingerprint(
                frames = outFrames,
                durationMs = durationMs,
                avgPaDb = avgDb
            )
        }

        private fun normalizeInPlace(vec: FloatArray) {
            var sumSq = 0f
            for (v in vec) sumSq += v * v
            val norm = kotlin.math.sqrt(sumSq.toDouble()).toFloat().coerceAtLeast(1e-6f)
            for (i in vec.indices) vec[i] /= norm
        }
    }
}
