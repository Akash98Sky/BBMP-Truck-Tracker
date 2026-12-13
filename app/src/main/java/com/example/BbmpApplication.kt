package com.example

import android.app.Application
import com.example.data.local.BbmpDatabase
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.TruckTrackerRepository
import com.example.scheduler.WindowScheduler
import com.example.service.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BbmpApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: BbmpDatabase by lazy { BbmpDatabase.getInstance(this) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val trackerRepository: TruckTrackerRepository by lazy {
        TruckTrackerRepository(
            pickupEventDao = database.pickupEventDao(),
            jingleProfileDao = database.jingleProfileDao()
        )
    }

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        appScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            WindowScheduler.syncSchedule(this@BbmpApplication, settings)
        }
    }
}
