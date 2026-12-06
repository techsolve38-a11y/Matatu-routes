package com.destinationalert.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertTrigger

@Entity(
    tableName = "destinations",
    indices = [Index("is_saved"), Index("last_used_at"), Index("place_id")],
)
data class DestinationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val address: String?,
    @ColumnInfo(name = "place_id") val placeId: String?,
    @ColumnInfo(name = "is_saved") val isSaved: Boolean,
    @ColumnInfo(name = "last_used_at") val lastUsedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/**
 * A journey. The destination is denormalised (name + coordinates) so history and an in-progress
 * journey survive the user deleting the saved destination, and so monitoring never needs a join.
 */
@Entity(
    tableName = "journeys",
    foreignKeys = [
        ForeignKey(
            entity = DestinationEntity::class,
            parentColumns = ["id"],
            childColumns = ["destination_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("destination_id"), Index("status"), Index("created_at")],
)
data class JourneyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "destination_id") val destinationId: Long?,
    @ColumnInfo(name = "destination_name") val destinationName: String,
    @ColumnInfo(name = "destination_lat") val destinationLat: Double,
    @ColumnInfo(name = "destination_lon") val destinationLon: Double,
    val status: JourneyStatus,
    @ColumnInfo(name = "eta_alerts_enabled") val etaAlertsEnabled: Boolean,
    /** Google encoded polyline of the route, stored so route matching works offline. */
    @ColumnInfo(name = "route_polyline") val routePolyline: String?,
    @ColumnInfo(name = "route_duration_s") val routeDurationSeconds: Long?,
    @ColumnInfo(name = "route_distance_m") val routeDistanceMeters: Double?,
    /** Comma-separated [AlertLevel] names already fired or superseded. */
    @ColumnInfo(name = "handled_levels") val handledLevels: String,
    @ColumnInfo(name = "last_remaining_m") val lastRemainingMeters: Double?,
    @ColumnInfo(name = "last_fix_at") val lastFixAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "started_at") val startedAt: Long?,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
)

/** Snapshot of the alert thresholds a journey was started with. */
@Entity(
    tableName = "alert_rules",
    foreignKeys = [ForeignKey(entity = JourneyEntity::class, parentColumns = ["id"], childColumns = ["journey_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["journey_id", "level"], unique = true)],
)
data class AlertRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "journey_id") val journeyId: Long,
    val level: AlertLevel,
    @ColumnInfo(name = "distance_m") val distanceMeters: Int,
    @ColumnInfo(name = "eta_s") val etaSeconds: Int?,
    val enabled: Boolean,
)

@Entity(
    tableName = "alert_events",
    foreignKeys = [ForeignKey(entity = JourneyEntity::class, parentColumns = ["id"], childColumns = ["journey_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("journey_id")],
)
data class AlertEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "journey_id") val journeyId: Long,
    val level: AlertLevel,
    val trigger: AlertTrigger,
    @ColumnInfo(name = "triggered_at") val triggeredAt: Long,
    @ColumnInfo(name = "remaining_m") val remainingMeters: Double,
    @ColumnInfo(name = "eta_s") val etaSeconds: Long?,
    @ColumnInfo(name = "acknowledged_at") val acknowledgedAt: Long?,
)

/** Sparse breadcrumbs (at most one per 30 s), purged by retention policy. Never uploaded. */
@Entity(
    tableName = "journey_locations",
    foreignKeys = [ForeignKey(entity = JourneyEntity::class, parentColumns = ["id"], childColumns = ["journey_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("journey_id"), Index("recorded_at")],
)
data class JourneyLocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "journey_id") val journeyId: Long,
    val latitude: Double,
    val longitude: Double,
    @ColumnInfo(name = "accuracy_m") val accuracyMeters: Float?,
    @ColumnInfo(name = "speed_mps") val speedMps: Float?,
    @ColumnInfo(name = "recorded_at") val recordedAt: Long,
)

/** Per-level audio behaviour. One row per [AlertLevel]; absent rows fall back to defaults. */
@Entity(tableName = "audio_profiles")
data class AudioProfileEntity(
    @PrimaryKey val level: AlertLevel,
    @ColumnInfo(name = "sound_key") val soundKey: String,
    val volume: Float,
    @ColumnInfo(name = "repeat_count") val repeatCount: Int,
    val vibrate: Boolean,
    val speak: Boolean,
)

enum class AudioAssetKind { MUSIC, RECORDING }

/** A user-provided sound: a music file picked from the device or a recorded message. */
@Entity(tableName = "audio_assets", indices = [Index(value = ["uri"], unique = true)])
data class AudioAssetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val kind: AudioAssetKind,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

data class JourneyWithDetails(
    @Embedded val journey: JourneyEntity,
    @Relation(parentColumn = "id", entityColumn = "journey_id") val rules: List<AlertRuleEntity>,
    @Relation(parentColumn = "id", entityColumn = "journey_id") val events: List<AlertEventEntity>,
)
