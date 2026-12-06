package com.destinationalert.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.destinationalert.di.ApplicationScope
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.location.LocationPermissions
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Handles notification actions: stop alarm, pause, resume, cancel, complete. */
@AndroidEntryPoint
class AlertActionReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: JourneyController
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val journeyId = intent.getLongExtra(EXTRA_JOURNEY_ID, -1L)
        if (journeyId <= 0) return
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_STOP_ALARM -> controller.acknowledgeAlert(journeyId)
                    ACTION_PAUSE -> controller.pause(journeyId)
                    ACTION_RESUME -> controller.resume(journeyId)
                    ACTION_CANCEL -> controller.cancel(journeyId)
                    ACTION_COMPLETE -> controller.complete(journeyId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_JOURNEY_ID = "journey_id"
        const val ACTION_STOP_ALARM = "com.destinationalert.action.STOP_ALARM"
        const val ACTION_PAUSE = "com.destinationalert.action.PAUSE"
        const val ACTION_RESUME = "com.destinationalert.action.RESUME"
        const val ACTION_CANCEL = "com.destinationalert.action.CANCEL"
        const val ACTION_COMPLETE = "com.destinationalert.action.COMPLETE"
    }
}

/** Receives OS geofence transitions and forwards them to the journey service (restarting it if needed). */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Log.w(TAG, "Geofence error ${event.errorCode}")
            return
        }
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        event.triggeringGeofences.orEmpty()
            .mapNotNull { GeofenceManager.parse(it.requestId) }
            .maxByOrNull { it.second.ordinal }
            ?.let { (journeyId, level) ->
                try {
                    // Geofence transitions are exempt from background foreground-service start limits.
                    ContextCompat.startForegroundService(context, JourneyService.geofenceIntent(context, journeyId, level))
                } catch (e: IllegalStateException) {
                    Log.e(TAG, "Could not start journey service from geofence", e)
                }
            }
    }

    private companion object {
        const val TAG = "GeofenceReceiver"
    }
}

/** Restores monitoring of an in-progress journey after a reboot or app update. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var journeys: JourneyRepository
    @Inject lateinit var notifications: JourneyNotifications
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        scope.launch {
            try {
                val active = journeys.getActive() ?: return@launch
                if (!active.status.isMonitoring) return@launch
                // A location foreground service may only start from the background with
                // "Allow all the time" permission; otherwise ask the user to reopen the app.
                if (LocationPermissions.hasBackground(context)) {
                    try {
                        ContextCompat.startForegroundService(context, JourneyService.startIntent(context, active.id))
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "Could not restart journey service after boot", e)
                        notifications.showResumeNeeded(active.destination.name)
                    }
                } else {
                    notifications.showResumeNeeded(active.destination.name)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
