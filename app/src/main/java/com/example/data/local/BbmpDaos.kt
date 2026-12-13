package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PickupEventDao {
    @Query("SELECT * FROM pickup_events ORDER BY timestampMs DESC")
    fun observeAllEvents(): Flow<List<PickupEventEntity>>

    @Query("SELECT * FROM pickup_events WHERE dateKey = :dateKey ORDER BY timestampMs DESC")
    fun observeEventsForDate(dateKey: String): Flow<List<PickupEventEntity>>

    @Query("SELECT * FROM pickup_events WHERE dateKey = :dateKey AND handedOver = 1 ORDER BY handedOverAtMs DESC LIMIT 1")
    fun observeTodayHandover(dateKey: String): Flow<PickupEventEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: PickupEventEntity): Long

    @Query("UPDATE pickup_events SET handedOver = 1, handedOverAtMs = :handedOverAtMs WHERE id = :eventId")
    suspend fun markEventCollected(eventId: Long, handedOverAtMs: Long)

    @Query("UPDATE pickup_events SET handedOver = 1, handedOverAtMs = :handedOverAtMs WHERE dateKey = :dateKey AND handedOver = 0")
    suspend fun markAllTodayCollected(dateKey: String, handedOverAtMs: Long): Int

    @Query("DELETE FROM pickup_events WHERE id = :eventId")
    suspend fun deleteEvent(eventId: Long)

    @Query("DELETE FROM pickup_events")
    suspend fun clearAll()
}

@Dao
interface JingleProfileDao {
    @Query("SELECT * FROM jingle_profiles ORDER BY createdAtMs DESC")
    fun observeAllProfiles(): Flow<List<JingleProfileEntity>>

    @Query("SELECT * FROM jingle_profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: Long): JingleProfileEntity?

    @Query("SELECT * FROM jingle_profiles ORDER BY createdAtMs DESC")
    suspend fun getAllProfilesSnapshot(): List<JingleProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: JingleProfileEntity): Long

    @Query("DELETE FROM jingle_profiles WHERE id = :id")
    suspend fun deleteProfile(id: Long)
}
