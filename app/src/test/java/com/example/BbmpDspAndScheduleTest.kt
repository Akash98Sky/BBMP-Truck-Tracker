package com.example

import com.example.audio.AudioDspEngine
import com.example.audio.BbmpJingleDetector
import com.example.audio.BbmpTruckSimulator
import com.example.data.repository.DecodedJingleTemplate
import com.example.data.repository.TruckTrackerRepository
import com.example.domain.model.BengaluruWasteSchedule
import com.example.domain.model.DetectionMode
import com.example.domain.model.TrackerSettings
import com.example.domain.model.TruckProximity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.sin

class BbmpDspAndScheduleTest {

    @Test
    fun simulatorApproachingJingleTriggersSustainedAlertAndProximityEscalation() {
        val simulator = BbmpTruckSimulator()
        val detector = BbmpJingleDetector()
        val settings = TrackerSettings(
            detectionMode = DetectionMode.SPECTRAL_PA,
            noiseFloorDb = -54f,
            sensitivityThreshold = 0.58f,
            sustainedSecondsRequired = 3
        )

        val hopSize = AudioDspEngine.HOP_SIZE
        val sliding = ShortArray(AudioDspEngine.FFT_SIZE)
        var triggered = false
        var peakProximity = TruckProximity.QUIET
        var peakConfidence = 0f

        while (true) {
            val chunk = simulator.nextChunk(hopSize)
            System.arraycopy(sliding, hopSize, sliding, 0, hopSize)
            System.arraycopy(chunk.pcm, 0, sliding, hopSize, hopSize)

            val out = detector.processFrame(sliding, settings, emptyList())
            if (out.triggerAlertNow) triggered = true
            if (out.proximity.level > peakProximity.level) peakProximity = out.proximity
            if (out.confidence > peakConfidence) peakConfidence = out.confidence
            if (chunk.finished) break
        }

        assertTrue("Expected approaching simulated BBMP truck to trigger sustained alert", triggered)
        assertTrue("Expected high confidence (>= 0.65), got $peakConfidence", peakConfidence >= 0.65f)
        assertTrue(
            "Expected proximity to reach Approaching or At Your Gate, got $peakProximity",
            peakProximity.level >= TruckProximity.APPROACHING.level
        )
    }

    @Test
    fun shortSingleToneHornDoesNotTriggerFalseAlert() {
        val detector = BbmpJingleDetector()
        val settings = TrackerSettings(
            detectionMode = DetectionMode.SPECTRAL_PA,
            noiseFloorDb = -54f,
            sensitivityThreshold = 0.62f,
            sustainedSecondsRequired = 3
        )

        val sampleRate = AudioDspEngine.SAMPLE_RATE
        val hop = AudioDspEngine.HOP_SIZE
        val sliding = ShortArray(AudioDspEngine.FFT_SIZE)
        var triggered = false

        // 1.0 second loud 440 Hz single-tone car horn followed by 2 seconds of silence
        var sampleIdx = 0
        for (frameNum in 0 until 95) {
            val chunk = ShortArray(hop) {
                val t = sampleIdx++ / sampleRate.toDouble()
                if (t < 1.0) {
                    (sin(2.0 * PI * 440.0 * t) * 18000.0).toInt().toShort()
                } else {
                    0
                }
            }
            System.arraycopy(sliding, hop, sliding, 0, hop)
            System.arraycopy(chunk, 0, sliding, hop, hop)
            val out = detector.processFrame(sliding, settings, emptyList())
            if (out.triggerAlertNow) triggered = true
        }

        assertFalse("Short 1s car horn should NOT trigger 3s sustained BBMP alert", triggered)
    }

    @Test
    fun customJingleFingerprintSerializationAndSlidingCosineMatch() {
        // Generate 5 seconds of simulated jingle audio
        val sim = BbmpTruckSimulator()
        val totalSamples = AudioDspEngine.SAMPLE_RATE * 5
        val clip = ShortArray(totalSamples)
        var offset = 0
        while (offset < totalSamples) {
            val chunk = sim.nextChunk(AudioDspEngine.HOP_SIZE)
            val copyLen = minOf(chunk.pcm.size, totalSamples - offset)
            System.arraycopy(chunk.pcm, 0, clip, offset, copyLen)
            offset += copyLen
        }

        val extracted = BbmpJingleDetector.extractFingerprintFromPcm(clip)
        assertTrue("Expected >= 40 MFCC frames for 5s clip", extracted.frames.size >= 40)

        val serialized = TruckTrackerRepository.serializeFingerprint(extracted.frames)
        val restored = TruckTrackerRepository.deserializeFingerprint(serialized)
        assertEquals(extracted.frames.size, restored.size)

        val template = DecodedJingleTemplate(
            id = 1L,
            name = "Test Street Jingle",
            frames = restored,
            durationMs = extracted.durationMs
        )

        val selfSim = BbmpJingleDetector.slidingWindowCosineSimilarity(restored, template.frames)
        assertTrue("Expected high self-similarity (>= 0.85), got $selfSim", selfSim >= 0.85f)
    }

    @Test
    fun bengaluruWasteScheduleAlternatesDryAndWetOnly() {
        assertEquals(2, com.example.domain.model.WasteStreamType.entries.size)

        val day1 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 9, 7, 30, 0) }
        val day2 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 10, 7, 30, 0) }
        val day3 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 11, 7, 30, 0) }
        val day4 = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 12, 7, 30, 0) }

        val g1 = BengaluruWasteSchedule.getTodayGuidance(day1)
        val g2 = BengaluruWasteSchedule.getTodayGuidance(day2)
        val g3 = BengaluruWasteSchedule.getTodayGuidance(day3)
        val g4 = BengaluruWasteSchedule.getTodayGuidance(day4)

        assertEquals(1, g1.activeStreamsToday.size)
        assertEquals(1, g2.activeStreamsToday.size)
        assertTrue(g1.isDryWasteDay != g2.isDryWasteDay)
        assertEquals(g1.isDryWasteDay, g3.isDryWasteDay)
        assertEquals(g2.isDryWasteDay, g4.isDryWasteDay)

        val g1Swapped = BengaluruWasteSchedule.getTodayGuidance(day1, swapAlternateDay = true)
        assertTrue(g1Swapped.isDryWasteDay != g1.isDryWasteDay)
    }

    @Test
    fun windowCountdownCorrectlyDistinguishesInsideAndOutsideWindow() {
        val settings = TrackerSettings(
            windowStartMinutes = 6 * 60 + 30,
            windowEndMinutes = 9 * 60 + 30
        )

        val inside = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 8, 8, 0, 0) // 08:00 AM -> 1h 30m left
        }.timeInMillis
        val insideState = BengaluruWasteSchedule.computeWindowCountdown(settings, inside)
        assertTrue(insideState.isInsideWindow)
        assertEquals("01:30:00", insideState.formattedCountdown)

        val outside = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 8, 5, 30, 0) // 05:30 AM -> 1h 00m until 6:30 AM
        }.timeInMillis
        val outsideState = BengaluruWasteSchedule.computeWindowCountdown(settings, outside)
        assertFalse(outsideState.isInsideWindow)
        assertEquals("01:00:00", outsideState.formattedCountdown)
    }

    @Test
    fun resolveMinutesOfDayHandlesTwelveAmAndPmWithoutTwelveHourShift() {
        // 12:10 AM should always be 00:10 (10 minutes), even if Material3 TimePicker reports hour=12
        val twelveTenAmFrom12 = BengaluruWasteSchedule.resolveMinutesOfDay(12, 10, isAfternoon = false)
        val twelveTenAmFrom0 = BengaluruWasteSchedule.resolveMinutesOfDay(0, 10, isAfternoon = false)
        assertEquals(10, twelveTenAmFrom12)
        assertEquals(10, twelveTenAmFrom0)
        assertEquals("12:10 AM", BengaluruWasteSchedule.formatMinutesOfDay(twelveTenAmFrom12))

        // 12:10 PM should always be 12:10 (730 minutes)
        val twelveTenPm = BengaluruWasteSchedule.resolveMinutesOfDay(12, 10, isAfternoon = true)
        assertEquals(12 * 60 + 10, twelveTenPm)
        assertEquals("12:10 PM", BengaluruWasteSchedule.formatMinutesOfDay(twelveTenPm))

        // 07:45 AM vs 07:45 PM
        assertEquals(7 * 60 + 45, BengaluruWasteSchedule.resolveMinutesOfDay(7, 45, isAfternoon = false))
        assertEquals(19 * 60 + 45, BengaluruWasteSchedule.resolveMinutesOfDay(7, 45, isAfternoon = true))
        assertEquals(7 * 60 + 45, BengaluruWasteSchedule.resolveMinutesOfDay(19, 45, isAfternoon = false))
    }
}
