package com.example

import android.app.Application
import com.example.data.local.RideScanDatabase
import com.example.data.preferences.DriverSettingsStore
import com.example.data.repository.RideRepository
import com.example.service.RideNotificationHelper

class RotaLucroApp : Application() {

    val database: RideScanDatabase by lazy { RideScanDatabase.getInstance(this) }
    val settingsStore: DriverSettingsStore by lazy { DriverSettingsStore(this) }
    val rideRepository: RideRepository by lazy {
        RideRepository(
            dao = database.rideScanDao(),
            expenseDao = database.expenseDao(),
            settingsStore = settingsStore
        )
    }

    override fun onCreate() {
        super.onCreate()
        RideNotificationHelper.createNotificationChannels(this)
    }
}
