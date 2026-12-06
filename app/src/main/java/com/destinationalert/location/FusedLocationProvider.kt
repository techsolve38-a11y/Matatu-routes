package com.destinationalert.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import android.util.Log
import com.destinationalert.domain.engine.LocationPriority
import com.destinationalert.domain.engine.SamplingConfig
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationSample
import com.destinationalert.domain.repository.LocationProvider
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production [LocationProvider] backed by Google Play services' fused location provider.
 * Works fully offline: GNSS needs no data connection (A-GPS only speeds up the first fix).
 *
 * Callers must hold location permission; [LocationPermissions] checks this before a journey starts.
 */
@Singleton
class FusedLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : LocationProvider {

    private val client = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    override fun locationUpdates(config: SamplingConfig): Flow<LocationSample> = callbackFlow {
        val request = LocationRequest.Builder(config.priority.toPlayPriority(), config.intervalMillis)
            .setMinUpdateIntervalMillis(config.minIntervalMillis)
            .setWaitForAccurateLocation(false)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { trySend(it.toSample()) }
            }
        }
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper()).await()
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission missing when requesting updates", e)
            close(e)
            return@callbackFlow
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    @SuppressLint("MissingPermission")
    override suspend fun currentLocation(): LocationSample? = try {
        withTimeoutOrNull(15_000) {
            client.getCurrentLocation(
                CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY).setMaxUpdateAgeMillis(60_000).build(),
                null,
            ).await()?.toSample()
        } ?: client.lastLocation.await()?.toSample()
    } catch (e: SecurityException) {
        Log.w(TAG, "No location permission for current location", e)
        null
    }

    private fun LocationPriority.toPlayPriority() = when (this) {
        LocationPriority.HIGH_ACCURACY -> Priority.PRIORITY_HIGH_ACCURACY
        LocationPriority.BALANCED -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
    }

    private companion object {
        const val TAG = "FusedLocationProvider"
    }
}

fun Location.toSample() = LocationSample(
    point = GeoPoint(latitude, longitude),
    accuracyMeters = if (hasAccuracy()) accuracy else null,
    speedMps = if (hasSpeed()) speed else null,
    bearingDegrees = if (hasBearing()) bearing else null,
    timestampMillis = time,
)
