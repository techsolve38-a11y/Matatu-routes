package com.destinationalert.domain.repository

import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.engine.SamplingConfig
import com.destinationalert.domain.model.AlertEvent
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.Journey
import com.destinationalert.domain.model.JourneyWithEvents
import com.destinationalert.domain.model.LocationSample
import com.destinationalert.domain.model.Route
import kotlinx.coroutines.flow.Flow

interface DestinationRepository {
    fun observeSaved(): Flow<List<Destination>>
    fun observeRecent(limit: Int = 10): Flow<List<Destination>>
    suspend fun get(id: Long): Destination?
    /** Inserts or updates; returns the id. */
    suspend fun upsert(destination: Destination): Long
    suspend fun setSaved(id: Long, saved: Boolean)
    suspend fun rename(id: Long, name: String)
    suspend fun delete(id: Long)
}

interface JourneyRepository {
    fun observeActive(): Flow<Journey?>
    suspend fun getActive(): Journey?
    suspend fun get(id: Long): Journey?
    fun observeHistory(): Flow<List<JourneyWithEvents>>
    suspend fun create(journey: Journey): Long
    suspend fun updateStatus(id: Long, status: JourneyStatus, atMillis: Long)
    suspend fun updateProgress(id: Long, remainingMeters: Double?, lastFixAtMillis: Long?, handledLevels: Set<AlertLevel>)
    suspend fun recordAlert(event: AlertEvent): Long
    suspend fun acknowledgeAlerts(journeyId: Long, atMillis: Long)
    /** Sparse breadcrumb used for recovery/diagnostics only; purged by [purgeLocationsOlderThan]. */
    suspend fun recordLocation(journeyId: Long, sample: LocationSample)
    suspend fun purgeLocationsOlderThan(cutoffMillis: Long)
    suspend fun deleteHistory()
}

/** Abstraction over the platform location provider (fused provider in production, simulator in tests). */
interface LocationProvider {
    fun locationUpdates(config: SamplingConfig): Flow<LocationSample>
    suspend fun currentLocation(): LocationSample?
}

/** Abstraction over a routing service. Implementations must return null rather than throw on network failure. */
interface RouteProvider {
    val isConfigured: Boolean
    suspend fun route(origin: GeoPoint, destination: GeoPoint): RouteResult
}

sealed interface RouteResult {
    data class Success(val route: Route) : RouteResult
    data class Failure(val reason: String) : RouteResult
    data object NotConfigured : RouteResult
}
