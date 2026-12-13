package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PickupEventEntity::class, JingleProfileEntity::class],
    version = 2,
    exportSchema = false
)
abstract class BbmpDatabase : RoomDatabase() {
    abstract fun pickupEventDao(): PickupEventDao
    abstract fun jingleProfileDao(): JingleProfileDao

    companion object {
        @Volatile
        private var INSTANCE: BbmpDatabase? = null

        fun getInstance(context: Context): BbmpDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BbmpDatabase::class.java,
                    "namma_bbmp_tracker.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
