package com.destinationalert.data.repository

import com.destinationalert.data.local.AlertEventDao
import com.destinationalert.data.local.AlertEventEntity
import com.destinationalert.data.local.AlertRuleEntity
import com.destinationalert.data.local.DestinationDao
import com.destinationalert.data.local.DestinationEntity
import com.destinationalert.data.local.JourneyDao
import com.destinationalert.data.local.JourneyEntity
import com.destinationalert.data.local.JourneyLocationDao
import com.destinationalert.data.local.JourneyLocationEntity
import com.destinationalert.data.local.JourneyWithDetails
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.engine.PolylineCodec
import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertEvent
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.Journey
import com.destinationalert.domain.model.JourneyWithEvents
import com.destinationalert.domain.model.LocationSample
import com.destinationalert.domain.model.Route
import com.destinationalert.domain.repository.DestinationRepository
import com.destinationalert.domain.repository.JourneyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomDestinationRepository @Inject constructor(
    private val dao: DestinationDao,
    private val clock: Clock,
) : DestinationRepository {

    override fun observeSaved(): Flow<List<Destination>> = dao.observeSaved().map { list -> list.map { it.toDomain() } }
    override fun observeRecent(limit: Int): Flow<List<Destination>> = dao.observeRecent(limit).map { list -> list.map { it.toDomain() } }
    override suspend fun get(id: Long): Destination? = dao.get(id)?.toDomain()

    /**
     * Inserts or updates. Destinations are de-duplicated by Places id, then by coordinates, so
     * choosing the same stop twice keeps a single "recent" entry.
     */
    override suspend fun upsert(destination: Destination): Long {
        val existing = when {
            destination.id != 0L -> dao.get(destination.id)
            destination.placeId != null -> dao.findByPlaceId(destination.placeId!!)
            else -> null
        } ?: dao.findByCoordinates(destination.point.latitude, destination.point.longitude)

        return if (existing != null) {
            dao.update(
                existing.copy(
                    name = destination.name.ifBlank { existing.name },
                    latitude = destination.point.latitude,
                    longitude = destination.point.longitude,
                    address = destination.address ?: existing.address,
                    placeId = destination.placeId ?: existing.placeId,
                    // An explicit id means the caller edited this destination; otherwise never un-save a match.
                    isSaved = if (destination.id != 0L) destination.isSaved else existing.isSaved || destination.isSaved,
                    lastUsedAt = destination.lastUsedAtMillis ?: existing.lastUsedAt,
                ),
            )
            existing.id
        } else {
            dao.insert(destination.toEntity(createdAt = clock.now()))
        }
    }

    override suspend fun setSaved(id: Long, saved: Boolean) = dao.setSaved(id, saved)
    override suspend fun rename(id: Long, name: String) = dao.rename(id, name.trim())
    override suspend fun delete(id: Long) = dao.delete(id)
}

@Singleton
class RoomJourneyRepository @Inject constructor(
    private val journeyDao: JourneyDao,
    private val alertEventDao: AlertEventDao,
    private val locationDao: JourneyLocationDao,
) : JourneyRepository {

    override fun observeActive(): Flow<Journey?> = journeyDao.observeActive().map { it?.toDomain() }
    override suspend fun getActive(): Journey? = journeyDao.getActive()?.toDomain()
    override suspend fun get(id: Long): Journey? = journeyDao.get(id)?.toDomain()

    override fun observeHistory(): Flow<List<JourneyWithEvents>> = journeyDao.observeHistory().map { list ->
        list.map { d -> JourneyWithEvents(d.toDomain(), d.events.map { it.toDomain() }.sortedBy { it.triggeredAtMillis }) }
    }

    override suspend fun create(journey: Journey): Long {
        val entity = JourneyEntity(
            destinationId = journey.destination.id.takeIf { it != 0L },
            destinationName = journey.destination.name,
            destinationLat = journey.destination.point.latitude,
            destinationLon = journey.destination.point.longitude,
            status = journey.status,
            etaAlertsEnabled = journey.alertConfig.etaAlertsEnabled,
            routePolyline = journey.route?.let { PolylineCodec.encode(it.points) },
            routeDurationSeconds = journey.route?.durationSeconds,
            routeDistanceMeters = journey.route?.distanceMeters,
            handledLevels = encodeLevels(journey.handledLevels),
            lastRemainingMeters = journey.lastRemainingMeters,
            lastFixAt = journey.lastFixAtMillis,
            createdAt = journey.createdAtMillis,
            startedAt = journey.startedAtMillis,
            endedAt = journey.endedAtMillis,
        )
        return journeyDao.insertWithRules(entity) { id ->
            journey.alertConfig.thresholds.map { t ->
                AlertRuleEntity(journeyId = id, level = t.level, distanceMeters = t.distanceMeters, etaSeconds = t.etaSeconds, enabled = t.enabled)
            }
        }
    }

    override suspend fun updateStatus(id: Long, status: JourneyStatus, atMillis: Long) {
        journeyDao.updateStatus(
            id = id,
            status = status,
            startedAt = if (status == JourneyStatus.ACTIVE) atMillis else null,
            endedAt = if (status.isTerminal) atMillis else null,
        )
    }

    override suspend fun updateProgress(id: Long, remainingMeters: Double?, lastFixAtMillis: Long?, handledLevels: Set<AlertLevel>) =
        journeyDao.updateProgress(id, remainingMeters, lastFixAtMillis, encodeLevels(handledLevels))

    override suspend fun recordAlert(event: AlertEvent): Long = alertEventDao.insert(
        AlertEventEntity(
            journeyId = event.journeyId,
            level = event.level,
            trigger = event.trigger,
            triggeredAt = event.triggeredAtMillis,
            remainingMeters = event.remainingMeters,
            etaSeconds = event.etaSeconds,
            acknowledgedAt = event.acknowledgedAtMillis,
        ),
    )

    override suspend fun acknowledgeAlerts(journeyId: Long, atMillis: Long) = alertEventDao.acknowledgeAll(journeyId, atMillis)

    override suspend fun recordLocation(journeyId: Long, sample: LocationSample) {
        val last = locationDao.lastRecordedAt(journeyId)
        if (last != null && sample.timestampMillis - last < BREADCRUMB_INTERVAL_MILLIS) return
        locationDao.insert(
            JourneyLocationEntity(
                journeyId = journeyId,
                latitude = sample.point.latitude,
                longitude = sample.point.longitude,
                accuracyMeters = sample.accuracyMeters,
                speedMps = sample.speedMps,
                recordedAt = sample.timestampMillis,
            ),
        )
    }

    override suspend fun purgeLocationsOlderThan(cutoffMillis: Long) = locationDao.deleteOlderThan(cutoffMillis)

    suspend fun purgeFinishedJourneyLocations() = locationDao.deleteForFinishedJourneys()

    override suspend fun deleteHistory() {
        locationDao.deleteForFinishedJourneys()
        journeyDao.deleteFinished()
    }

    companion object {
        const val BREADCRUMB_INTERVAL_MILLIS = 30_000L
    }
}

/** Injectable time source so repositories and services are testable. */
fun interface Clock {
    fun now(): Long

    companion object {
        val SYSTEM = Clock { System.currentTimeMillis() }
    }
}

internal fun encodeLevels(levels: Set<AlertLevel>): String = levels.sortedBy { it.ordinal }.joinToString(",") { it.name }

internal fun decodeLevels(s: String): Set<AlertLevel> =
    s.split(',').mapNotNull { name -> AlertLevel.entries.firstOrNull { it.name == name.trim() } }.toSet()

internal fun DestinationEntity.toDomain() = Destination(
    id = id,
    name = name,
    point = GeoPoint(latitude, longitude),
    address = address,
    placeId = placeId,
    isSaved = isSaved,
    lastUsedAtMillis = lastUsedAt,
    createdAtMillis = createdAt,
)

internal fun Destination.toEntity(createdAt: Long) = DestinationEntity(
    id = 0,
    name = name,
    latitude = point.latitude,
    longitude = point.longitude,
    address = address,
    placeId = placeId,
    isSaved = isSaved,
    lastUsedAt = lastUsedAtMillis,
    createdAt = createdAt,
)

internal fun AlertEventEntity.toDomain() = AlertEvent(
    id = id,
    journeyId = journeyId,
    level = level,
    trigger = trigger,
    triggeredAtMillis = triggeredAt,
    remainingMeters = remainingMeters,
    etaSeconds = etaSeconds,
    acknowledgedAtMillis = acknowledgedAt,
)

internal fun JourneyWithDetails.toDomain(): Journey {
    val j = journey
    val thresholds = if (rules.isEmpty()) AlertConfig.DEFAULT.thresholds else rules.sortedBy { it.level.ordinal }.map {
        AlertThreshold(it.level, it.distanceMeters, it.etaSeconds, it.enabled)
    }
    val routePoints = j.routePolyline?.let { encoded ->
        runCatching { PolylineCodec.decode(encoded) }
            // Fall back to straight-line monitoring rather than failing the journey.
            .onFailure { android.util.Log.w("JourneyRepository", "Stored route for journey ${j.id} is corrupt; ignoring it", it) }
            .getOrNull()
    }
    return Journey(
        id = j.id,
        destination = Destination(
            id = j.destinationId ?: 0,
            name = j.destinationName,
            point = GeoPoint(j.destinationLat, j.destinationLon),
        ),
        status = j.status,
        alertConfig = AlertConfig(thresholds, j.etaAlertsEnabled),
        route = routePoints?.takeIf { it.size >= 2 }?.let { Route(it, j.routeDurationSeconds, j.routeDistanceMeters) },
        createdAtMillis = j.createdAt,
        startedAtMillis = j.startedAt,
        endedAtMillis = j.endedAt,
        handledLevels = decodeLevels(j.handledLevels),
        lastRemainingMeters = j.lastRemainingMeters,
        lastFixAtMillis = j.lastFixAt,
    )
}
