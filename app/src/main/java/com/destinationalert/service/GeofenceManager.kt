package com.destinationalert.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.Journey
import com.destinationalert.location.LocationPermissions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/**
 * Safety net: registers OS geofences around the destination for the PREPARE and FINAL levels.
 * The OS keeps monitoring geofences even if aggressive battery management kills our service,
 * and a geofence transition is allowed to restart the foreground service.
 *
 * Requires background location permission ("Allow all the time"); without it this is skipped and
 * the foreground service alone provides monitoring.
 */
@Singleton
class GeofenceManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val client = LocationServices.getGeofencingClient(context)

    fun isAvailable(): Boolean = LocationPermissions.hasFine(context) && LocationPermissions.hasBackground(context)

    @SuppressLint("MissingPermission")
    suspend fun register(journey: Journey) {
        if (!isAvailable()) {
            Log.i(TAG, "Background location not granted; geofence safety net disabled")
            return
        }
        val fences = listOf(AlertLevel.PREPARE, AlertLevel.FINAL).mapNotNull { level ->
            val t = journey.alertConfig.threshold(level)?.takeIf { it.enabled && level !in journey.handledLevels } ?: return@mapNotNull null
            Geofence.Builder()
                .setRequestId(requestId(journey.id, level))
                .setCircularRegion(journey.destination.point.latitude, journey.destination.point.longitude, max(MIN_RADIUS, t.distanceMeters.toFloat()))
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .setExpirationDuration(EXPIRY_MILLIS)
                .setNotificationResponsiveness(30_000)
                .build()
        }
        if (fences.isEmpty()) return
        val request = GeofencingRequest.Builder()
            // Do not trigger for fences we are already inside; the service handles those.
            .setInitialTrigger(0)
            .addGeofences(fences)
            .build()
        try {
            client.addGeofences(request, pendingIntent()).await()
        } catch (e: ApiException) {
            // E.g. GEOFENCE_NOT_AVAILABLE when the user disabled Google location accuracy.
            Log.w(TAG, "Geofence registration failed: ${e.statusCode}", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Geofence registration not permitted", e)
        }
    }

    suspend fun remove(journeyId: Long) {
        try {
            client.removeGeofences(AlertLevel.entries.map { requestId(journeyId, it) }).await()
        } catch (e: ApiException) {
            Log.w(TAG, "Geofence removal failed: ${e.statusCode}", e)
        }
    }

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, GeofenceReceiver::class.java),
        // Geofencing fills in extras, so the intent must be mutable.
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    companion object {
        private const val TAG = "GeofenceManager"
        private const val MIN_RADIUS = 150f
        private const val EXPIRY_MILLIS = 12 * 60 * 60 * 1000L

        fun requestId(journeyId: Long, level: AlertLevel) = "journey-$journeyId-${level.name}"

        fun parse(requestId: String): Pair<Long, AlertLevel>? {
            val parts = requestId.split('-')
            if (parts.size != 3 || parts[0] != "journey") return null
            val id = parts[1].toLongOrNull() ?: return null
            val level = AlertLevel.entries.firstOrNull { it.name == parts[2] } ?: return null
            return id to level
        }
    }
}
