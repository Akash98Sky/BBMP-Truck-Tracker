package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pickup_events")
data class PickupEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val dateKey: String, // YYYY-MM-DD
    val eventType: String, // TRUCK_DETECTED, HANDED_OVER, SIMULATED_DETECTION
    val detectionMode: String,
    val peakConfidence: Float,
    val peakDb: Float,
    val proximityReached: String,
    val jingleLabel: String,
    val wasteTypesSummary: String,
    val handedOver: Boolean = false,
    val handedOverAtMs: Long? = null
)

@Entity(tableName = "jingle_profiles")
data class JingleProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sourceType: String, // RECORDED, IMPORTED
    val durationMs: Long,
    val frameCount: Int,
    val featureDims: Int,
    val fingerprintData: String, // Pipe-delimited frames of comma-separated floats
    val avgPaDb: Float,
    val audioFilePath: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)
