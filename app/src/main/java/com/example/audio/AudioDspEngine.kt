package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class FrameFeatures(
    val paBandDb: Float,
    val totalDb: Float,
    val paBandConcentration: Float,
    val harmonicTonality: Float,
    val spectralFlux: Float,
    val dominantFreqHz: Float,
    val mfcc: FloatArray,
    val visualSpectrum32: List<Float>,
    val waveform48: List<Float>
)

/**
 * On-device 16 kHz PCM DSP engine implementing:
 * - 1024-point Hann-windowed Radix-2 Cooley-Tukey FFT
 * - 300–3,400 Hz PA horn loudspeaker bandpass metrics
 * - Spectral flatness / harmonic salience & spectral flux
 * - 26-band Mel filterbank + DCT-II -> 13-dim L2-normalized MFCCs
 */
class AudioDspEngine(
    val sampleRate: Int = SAMPLE_RATE,
    val fftSize: Int = FFT_SIZE
) {
    private val halfFft = fftSize / 2
    private val binHz = sampleRate.toFloat() / fftSize.toFloat()
    private val paMinBin = max(1, (PA_LOW_HZ / binHz).toInt())
    private val paMaxBin = min(halfFft - 1, (PA_HIGH_HZ / binHz).toInt())

    private val hannWindow = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }

    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val magnitudes = FloatArray(halfFft)
    private val prevPaMagnitudes = FloatArray(halfFft)
    private var hasPrevFrame = false

    private val melFilters: Array<FloatArray> = buildMelFilterbank(
        numFilters = NUM_MEL_FILTERS,
        fftSize = fftSize,
        sampleRate = sampleRate,
        minFreqHz = 250f,
        maxFreqHz = 4000f
    )

    private val dctMatrix: Array<FloatArray> = Array(NUM_MFCC) { c ->
        FloatArray(NUM_MEL_FILTERS) { m ->
            cos(PI * (c + 1) * (m + 0.5) / NUM_MEL_FILTERS).toFloat()
        }
    }

    // Log-spaced bin edges for 32 visual spectrum bars spanning 100 Hz – 4,800 Hz
    private val visualBinRanges: Array<IntRange> = buildVisualBinRanges()

    fun reset() {
        prevPaMagnitudes.fill(0f)
        hasPrevFrame = false
    }

    fun analyzeFrame(pcmFrame: ShortArray): FrameFeatures {
        val count = min(pcmFrame.size, fftSize)
        var sumSq = 0.0
        for (i in 0 until fftSize) {
            val sample = if (i < count) pcmFrame[i] / 32768f else 0f
            sumSq += sample * sample
            real[i] = sample * hannWindow[i]
            imag[i] = 0f
        }

        val rms = sqrt(sumSq / fftSize.toDouble()).toFloat()
        val totalDb = (20.0 * log10(max(rms.toDouble(), 1e-6))).toFloat().coerceIn(-90f, 0f)

        fftInPlace(real, imag)

        // Compute magnitude spectrum
        var totalEnergy = 1e-12
        var paEnergy = 1e-12
        var maxPaMag = 0f
        var maxPaBin = paMinBin
        var paMagSum = 0.0
        var paLogMagSum = 0.0
        var fluxSum = 0.0
        val paBinCount = (paMaxBin - paMinBin + 1).coerceAtLeast(1)

        // Parseval normalization factor for Hann-windowed FFT
        val normScale = 2.0 / fftSize.toDouble()

        for (b in 1 until halfFft) {
            val re = real[b].toDouble()
            val im = imag[b].toDouble()
            val mag = sqrt(re * re + im * im) * normScale
            val magF = mag.toFloat()
            magnitudes[b] = magF
            val energy = mag * mag
            totalEnergy += energy

            if (b in paMinBin..paMaxBin) {
                paEnergy += energy
                paMagSum += mag
                paLogMagSum += ln(max(mag, 1e-9))
                if (magF > maxPaMag) {
                    maxPaMag = magF
                    maxPaBin = b
                }
                if (hasPrevFrame) {
                    val diff = magF - prevPaMagnitudes[b]
                    if (diff > 0f) fluxSum += diff
                }
                prevPaMagnitudes[b] = magF
            }
        }
        hasPrevFrame = true

        // PA-band RMS dBFS (calibrated so a full-scale sine in PA band reads ~0 dBFS)
        val paRms = sqrt(paEnergy * 1.33)
        val paBandDb = (20.0 * log10(max(paRms, 1e-6))).toFloat().coerceIn(-90f, 0f)

        val paConcentration = (paEnergy / totalEnergy).toFloat().coerceIn(0f, 1f)

        // Spectral flatness (Wiener entropy): 0 = pure tonal/melodic, 1 = flat white/traffic noise
        val geoMean = kotlin.math.exp(paLogMagSum / paBinCount)
        val arithMean = max(paMagSum / paBinCount, 1e-9)
        val flatness = (geoMean / arithMean).toFloat().coerceIn(0f, 1f)
        val crest = (maxPaMag / arithMean.toFloat()).coerceIn(1f, 30f)
        val crestScore = ((crest - 2.2f) / 10f).coerceIn(0f, 1f)
        val harmonicTonality = ((1f - flatness) * 0.65f + crestScore * 0.35f).coerceIn(0f, 1f)

        // Normalized spectral flux inside PA band
        val normFlux = (fluxSum / max(paMagSum, 1e-5)).toFloat().coerceIn(0f, 2f)
        val dominantFreqHz = maxPaBin * binHz

        // Compute 13-dim MFCC vector (L2 normalized)
        val logMel = FloatArray(NUM_MEL_FILTERS)
        for (m in 0 until NUM_MEL_FILTERS) {
            var melEnergy = 1e-10
            val filter = melFilters[m]
            for (b in 1 until halfFft) {
                val w = filter[b]
                if (w > 0f) {
                    val mag = magnitudes[b].toDouble()
                    melEnergy += mag * mag * w
                }
            }
            logMel[m] = ln(melEnergy).toFloat()
        }

        val mfcc = FloatArray(NUM_MFCC)
        var normSq = 0f
        for (c in 0 until NUM_MFCC) {
            var acc = 0f
            val row = dctMatrix[c]
            for (m in 0 until NUM_MEL_FILTERS) {
                acc += logMel[m] * row[m]
            }
            mfcc[c] = acc
            normSq += acc * acc
        }
        val mfccNorm = sqrt(normSq.toDouble()).toFloat().coerceAtLeast(1e-6f)
        for (c in 0 until NUM_MFCC) {
            mfcc[c] /= mfccNorm
        }

        // Visual 32-band spectrum normalized to 0..1
        val visualSpectrum = List(32) { idx ->
            val range = visualBinRanges[idx]
            var peak = 0f
            for (b in range) {
                if (b in 1 until halfFft && magnitudes[b] > peak) {
                    peak = magnitudes[b]
                }
            }
            val db = (20.0 * log10(max(peak.toDouble(), 1e-6))).toFloat()
            ((db + 75f) / 62f).coerceIn(0.03f, 1f)
        }

        // Downsampled 48-point waveform
        val step = max(1, count / 48)
        val waveform = List(48) { idx ->
            val pos = min(idx * step, max(0, count - 1))
            if (count > 0) (pcmFrame[pos] / 32768f).coerceIn(-1f, 1f) else 0f
        }

        return FrameFeatures(
            paBandDb = paBandDb,
            totalDb = totalDb,
            paBandConcentration = paConcentration,
            harmonicTonality = harmonicTonality,
            spectralFlux = normFlux,
            dominantFreqHz = dominantFreqHz,
            mfcc = mfcc,
            visualSpectrum32 = visualSpectrum,
            waveform48 = waveform
        )
    }

    private fun buildVisualBinRanges(): Array<IntRange> {
        val minHz = 100f
        val maxHz = 4800f
        return Array(32) { i ->
            val f0 = minHz * (maxHz / minHz).pow(i / 32f)
            val f1 = minHz * (maxHz / minHz).pow((i + 1) / 32f)
            val b0 = (f0 / binHz).toInt().coerceIn(1, halfFft - 1)
            val b1 = max(b0, (f1 / binHz).toInt().coerceIn(1, halfFft - 1))
            b0..b1
        }
    }

    private fun buildMelFilterbank(
        numFilters: Int,
        fftSize: Int,
        sampleRate: Int,
        minFreqHz: Float,
        maxFreqHz: Float
    ): Array<FloatArray> {
        fun hzToMel(hz: Float) = 2595f * log10(1f + hz / 700f)
        fun melToHz(mel: Float) = 700f * (10f.pow(mel / 2595f) - 1f)

        val melMin = hzToMel(minFreqHz)
        val melMax = hzToMel(maxFreqHz)
        val melPoints = FloatArray(numFilters + 2) { i ->
            melMin + (melMax - melMin) * i / (numFilters + 1)
        }
        val binPoints = IntArray(numFilters + 2) { i ->
            ((fftSize + 1) * melToHz(melPoints[i]) / sampleRate).toInt().coerceIn(1, fftSize / 2 - 1)
        }

        return Array(numFilters) { m ->
            val filter = FloatArray(fftSize / 2)
            val left = binPoints[m]
            val center = max(left + 1, binPoints[m + 1])
            val right = max(center + 1, binPoints[m + 2])
            for (b in left until center) {
                filter[b] = (b - left).toFloat() / (center - left).toFloat()
            }
            for (b in center..min(right, filter.lastIndex)) {
                filter[b] = (right - b).toFloat() / (right - center).toFloat()
            }
            filter
        }
    }

    private fun fftInPlace(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wLenRe = cos(angle).toFloat()
            val wLenIm = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val FFT_SIZE = 1024
        const val HOP_SIZE = 512
        const val PA_LOW_HZ = 300f
        const val PA_HIGH_HZ = 3400f
        const val NUM_MEL_FILTERS = 26
        const val NUM_MFCC = 13

        fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
            val len = min(a.size, b.size)
            if (len == 0) return 0f
            var dot = 0f
            var normA = 0f
            var normB = 0f
            for (i in 0 until len) {
                dot += a[i] * b[i]
                normA += a[i] * a[i]
                normB += b[i] * b[i]
            }
            val denom = sqrt((normA * normB).toDouble()).toFloat()
            return if (denom > 1e-6f) (dot / denom).coerceIn(-1f, 1f) else 0f
        }
    }
}
