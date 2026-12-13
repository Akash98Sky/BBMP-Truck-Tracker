package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

data class ImportedAudioClip(
    val displayName: String,
    val pcm16kMono: ShortArray
)

/**
 * Decodes user-selected audio files (MP3, M4A, WAV, OGG, AAC) via zero-permission
 * Storage Access Framework (SAF) Uri into 16 kHz mono 16-bit PCM for MFCC fingerprinting.
 */
object AudioFileImporter {

    private const val MAX_IMPORT_SECONDS = 12

    fun decodeAudioUriTo16kMono(context: Context, uri: Uri): Result<ImportedAudioClip> {
        return runCatching {
            val displayName = resolveDisplayName(context, uri) ?: "Imported BBMP Jingle"
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                var audioTrackIndex = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        format = f
                        break
                    }
                }
                require(audioTrackIndex >= 0 && format != null) {
                    "No audio track found in the selected file."
                }

                extractor.selectTrack(audioTrackIndex)
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                val inputSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

                val codec = MediaCodec.createDecoderByType(mime)
                val rawPcmBytes = ByteArrayOutputStream()
                val maxOutputBytes = inputSampleRate * channelCount * 2 * MAX_IMPORT_SECONDS

                try {
                    codec.configure(format, null, null, 0)
                    codec.start()

                    val bufferInfo = MediaCodec.BufferInfo()
                    var inputDone = false
                    var outputDone = false

                    while (!outputDone && rawPcmBytes.size() < maxOutputBytes) {
                        if (!inputDone) {
                            val inIdx = codec.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val inBuf = codec.getInputBuffer(inIdx)
                                if (inBuf != null) {
                                    val read = extractor.readSampleData(inBuf, 0)
                                    if (read < 0) {
                                        codec.queueInputBuffer(
                                            inIdx, 0, 0, 0L,
                                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                        )
                                        inputDone = true
                                    } else {
                                        codec.queueInputBuffer(
                                            inIdx, 0, read, extractor.sampleTime, 0
                                        )
                                        extractor.advance()
                                    }
                                }
                            }
                        }

                        val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                        if (outIdx >= 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                val chunk = ByteArray(bufferInfo.size)
                                outBuf.position(bufferInfo.offset)
                                outBuf.get(chunk)
                                rawPcmBytes.write(chunk)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                            outputDone = true
                        }
                    }
                } finally {
                    runCatching { codec.stop() }
                    runCatching { codec.release() }
                }

                val bytes = rawPcmBytes.toByteArray()
                require(bytes.size >= 4096) { "Audio clip is too short to fingerprint." }

                val totalShorts = bytes.size / 2
                val interleaved = ShortArray(totalShorts)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(interleaved)

                // Downmix to mono
                val monoCount = totalShorts / channelCount
                val mono = ShortArray(monoCount)
                for (i in 0 until monoCount) {
                    var sum = 0
                    for (ch in 0 until channelCount) {
                        sum += interleaved[i * channelCount + ch].toInt()
                    }
                    mono[i] = (sum / channelCount).toShort()
                }

                // Linear resample to 16 kHz
                val resampled = resampleTo16k(mono, inputSampleRate)
                ImportedAudioClip(
                    displayName = displayName.substringBeforeLast(".").ifBlank { "Imported Jingle" },
                    pcm16kMono = resampled
                )
            } finally {
                extractor.release()
            }
        }
    }

    private fun resampleTo16k(input: ShortArray, inputSampleRate: Int): ShortArray {
        val targetRate = AudioDspEngine.SAMPLE_RATE
        val maxTargetSamples = targetRate * MAX_IMPORT_SECONDS
        if (inputSampleRate == targetRate) {
            return if (input.size > maxTargetSamples) input.copyOf(maxTargetSamples) else input
        }
        val ratio = inputSampleRate.toDouble() / targetRate.toDouble()
        val outSize = min(maxTargetSamples, (input.size / ratio).toInt().coerceAtLeast(1))
        val out = ShortArray(outSize)
        for (i in 0 until outSize) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, input.lastIndex)
            val idx1 = min(idx0 + 1, input.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            val sample = input[idx0] * (1f - frac) + input[idx1] * frac
            out[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
