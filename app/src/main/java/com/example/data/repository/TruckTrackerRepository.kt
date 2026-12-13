package com.example.data.repository

import com.example.data.local.JingleProfileDao
import com.example.data.local.JingleProfileEntity
import com.example.data.local.PickupEventDao
import com.example.data.local.PickupEventEntity
import com.example.domain.model.BengaluruWasteSchedule
import com.example.domain.model.DetectionMode
import com.example.domain.model.TruckProximity
import kotlinx.coroutines.flow.Flow
import java.util.Locale

data class DecodedJingleTemplate(
    val id: Long,
    val name: String,
    val frames: List<FloatArray>,
    val durationMs: Long
)

class TruckTrackerRepository(
    private val pickupEventDao: PickupEventDao,
    private val jingleProfileDao: JingleProfileDao
) {
    val allEvents: Flow<List<PickupEventEntity>> = pickupEventDao.observeAllEvents()
    val allJingles: Flow<List<JingleProfileEntity>> = jingleProfileDao.observeAllProfiles()

    fun observeTodayHandover(dateKey: String = BengaluruWasteSchedule.getTodayGuidance().dateKey): Flow<PickupEventEntity?> =
        pickupEventDao.observeTodayHandover(dateKey)

    fun observeTodayEvents(dateKey: String = BengaluruWasteSchedule.getTodayGuidance().dateKey): Flow<List<PickupEventEntity>> =
        pickupEventDao.observeEventsForDate(dateKey)

    suspend fun recordDetection(
        isSimulated: Boolean,
        mode: DetectionMode,
        peakConfidence: Float,
        peakDb: Float,
        proximity: TruckProximity,
        jingleLabel: String,
        swapAlternateWasteDay: Boolean = false
    ): Long {
        val guidance = BengaluruWasteSchedule.getTodayGuidance(swapAlternateDay = swapAlternateWasteDay)
        val wasteSummary = guidance.activeStreamsToday.joinToString(" + ") { it.title }
        return pickupEventDao.insertEvent(
            PickupEventEntity(
                timestampMs = System.currentTimeMillis(),
                dateKey = guidance.dateKey,
                eventType = if (isSimulated) "SIMULATED_DETECTION" else "TRUCK_DETECTED",
                detectionMode = mode.shortLabel,
                peakConfidence = peakConfidence,
                peakDb = peakDb,
                proximityReached = proximity.displayTitle,
                jingleLabel = jingleLabel,
                wasteTypesSummary = wasteSummary,
                handedOver = false,
                handedOverAtMs = null
            )
        )
    }

    suspend fun markCollected(
        eventId: Long? = null,
        swapAlternateWasteDay: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val guidance = BengaluruWasteSchedule.getTodayGuidance(swapAlternateDay = swapAlternateWasteDay)
        if (eventId != null && eventId > 0L) {
            pickupEventDao.markEventCollected(eventId, now)
            return
        }
        val updatedCount = pickupEventDao.markAllTodayCollected(guidance.dateKey, now)
        if (updatedCount == 0) {
            val wasteSummary = guidance.activeStreamsToday.joinToString(" + ") { it.title }
            pickupEventDao.insertEvent(
                PickupEventEntity(
                    timestampMs = now,
                    dateKey = guidance.dateKey,
                    eventType = "HANDED_OVER",
                    detectionMode = "Manual Log",
                    peakConfidence = 1f,
                    peakDb = -35f,
                    proximityReached = TruckProximity.AT_YOUR_GATE.displayTitle,
                    jingleLabel = "Manual Waste Handover",
                    wasteTypesSummary = wasteSummary,
                    handedOver = true,
                    handedOverAtMs = now
                )
            )
        }
    }

    suspend fun deleteEvent(eventId: Long) = pickupEventDao.deleteEvent(eventId)

    suspend fun clearHistory() = pickupEventDao.clearAll()

    suspend fun saveJingleProfile(
        name: String,
        sourceType: String,
        durationMs: Long,
        frames: List<FloatArray>,
        avgPaDb: Float,
        audioFilePath: String? = null
    ): Long {
        val serialized = serializeFingerprint(frames)
        val dims = frames.firstOrNull()?.size ?: 13
        return jingleProfileDao.insertProfile(
            JingleProfileEntity(
                name = name.trim().ifEmpty { "My Street BBMP Jingle" },
                sourceType = sourceType,
                durationMs = durationMs,
                frameCount = frames.size,
                featureDims = dims,
                fingerprintData = serialized,
                avgPaDb = avgPaDb,
                audioFilePath = audioFilePath
            )
        )
    }

    suspend fun deleteJingleProfile(id: Long) = jingleProfileDao.deleteProfile(id)

    suspend fun loadDecodedTemplates(activeJingleId: Long?): List<DecodedJingleTemplate> {
        val entities = if (activeJingleId != null) {
            listOfNotNull(jingleProfileDao.getProfileById(activeJingleId))
                .ifEmpty { jingleProfileDao.getAllProfilesSnapshot() }
        } else {
            jingleProfileDao.getAllProfilesSnapshot()
        }
        return entities.mapNotNull { entity ->
            val frames = deserializeFingerprint(entity.fingerprintData)
            if (frames.isEmpty()) null else DecodedJingleTemplate(
                id = entity.id,
                name = entity.name,
                frames = frames,
                durationMs = entity.durationMs
            )
        }
    }

    companion object {
        fun serializeFingerprint(frames: List<FloatArray>): String =
            frames.joinToString("|") { frame ->
                frame.joinToString(",") { value ->
                    String.format(Locale.US, "%.4f", value)
                }
            }

        fun deserializeFingerprint(serialized: String): List<FloatArray> {
            if (serialized.isBlank()) return emptyList()
            return serialized.split("|").mapNotNull { frameStr ->
                val parts = frameStr.split(",")
                if (parts.isEmpty()) return@mapNotNull null
                val arr = FloatArray(parts.size)
                var valid = true
                for (i in parts.indices) {
                    val v = parts[i].toFloatOrNull()
                    if (v == null || v.isNaN() || v.isInfinite()) {
                        valid = false
                        break
                    }
                    arr[i] = v
                }
                if (valid) arr else null
            }
        }
    }
}
