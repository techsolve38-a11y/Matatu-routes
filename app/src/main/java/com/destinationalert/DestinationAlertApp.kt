package com.destinationalert

import android.app.Application
import android.util.Log
import com.destinationalert.data.repository.Clock
import com.destinationalert.data.repository.RoomJourneyRepository
import com.destinationalert.di.ApplicationScope
import com.destinationalert.service.JourneyNotifications
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class DestinationAlertApp : Application() {
    @Inject lateinit var notifications: JourneyNotifications
    @Inject lateinit var journeys: RoomJourneyRepository
    @Inject lateinit var clock: Clock
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
        applyRetentionPolicy()
    }

    /** Data minimisation: optional breadcrumbs are deleted 24 h after they were recorded. */
    private fun applyRetentionPolicy() {
        scope.launch {
            try {
                journeys.purgeLocationsOlderThan(clock.now() - BREADCRUMB_RETENTION_MILLIS)
            } catch (e: android.database.sqlite.SQLiteException) {
                Log.e("DestinationAlertApp", "Retention purge failed", e)
            }
        }
    }

    private companion object {
        const val BREADCRUMB_RETENTION_MILLIS = 24 * 60 * 60 * 1000L
    }
}
