package com.destinationalert.domain.model

/** A WGS-84 coordinate. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0) { "Latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "Longitude out of range: $longitude" }
    }
}

/**
 * A raw location fix as delivered by the platform location provider.
 *
 * @param accuracyMeters horizontal accuracy radius (68% confidence), null when unknown.
 * @param speedMps ground speed reported by the provider, null when unknown.
 * @param bearingDegrees direction of travel reported by the provider, null when unknown.
 * @param timestampMillis wall-clock time of the fix.
 */
data class LocationSample(
    val point: GeoPoint,
    val accuracyMeters: Float?,
    val speedMps: Float?,
    val bearingDegrees: Float?,
    val timestampMillis: Long,
)

/** Quality classification attached to every accepted (filtered) location. */
enum class LocationQuality { GOOD, FAIR, POOR }

/** A location that passed [com.destinationalert.domain.engine.LocationFilter]. */
data class FilteredLocation(
    /** Smoothed position. */
    val point: GeoPoint,
    /** Raw position as reported, for diagnostics. */
    val rawPoint: GeoPoint,
    val accuracyMeters: Float,
    /** Speed in m/s; either provider-reported or derived from consecutive fixes. */
    val speedMps: Float,
    val bearingDegrees: Float?,
    val timestampMillis: Long,
    val quality: LocationQuality,
)

data class Destination(
    val id: Long = 0,
    val name: String,
    val point: GeoPoint,
    val address: String? = null,
    val placeId: String? = null,
    val isSaved: Boolean = false,
    val lastUsedAtMillis: Long? = null,
    val createdAtMillis: Long = 0,
)

/** Alert levels ordered by urgency. Order matters: higher ordinal = more urgent. */
enum class AlertLevel { EARLY, PREPARE, FINAL }

/**
 * A single alert rule. The alert fires when EITHER condition is met:
 * remaining distance <= [distanceMeters], or a *trusted* ETA <= [etaSeconds].
 */
data class AlertThreshold(
    val level: AlertLevel,
    val distanceMeters: Int,
    val etaSeconds: Int?,
    val enabled: Boolean = true,
)

data class AlertConfig(
    val thresholds: List<AlertThreshold>,
    /** Whether ETA conditions may trigger alerts at all. Distance conditions always apply. */
    val etaAlertsEnabled: Boolean = true,
) {
    fun threshold(level: AlertLevel): AlertThreshold? = thresholds.firstOrNull { it.level == level }

    companion object {
        val DEFAULT = AlertConfig(
            thresholds = listOf(
                AlertThreshold(AlertLevel.EARLY, distanceMeters = 2_000, etaSeconds = 8 * 60),
                AlertThreshold(AlertLevel.PREPARE, distanceMeters = 1_000, etaSeconds = 4 * 60),
                AlertThreshold(AlertLevel.FINAL, distanceMeters = 300, etaSeconds = 90),
            ),
        )
    }
}

enum class DistanceKind {
    /** Great-circle distance; a lower bound of real travel distance. */
    STRAIGHT_LINE,

    /** Distance remaining along a known route polyline the passenger is matched to. */
    ROUTE,
}

data class RemainingDistance(val meters: Double, val kind: DistanceKind)

/** A route obtained from a routing service, stored with the journey for offline use. */
data class Route(
    val points: List<GeoPoint>,
    /** Provider-estimated travel time for the whole route, if known. */
    val durationSeconds: Long?,
    val distanceMeters: Double?,
) {
    init {
        require(points.size >= 2) { "A route needs at least two points" }
    }
}

data class EtaEstimate(
    val seconds: Long?,
    /** 0.0 (no confidence) .. 1.0 (high confidence). */
    val confidence: Double,
    val speedMps: Double?,
) {
    val isTrusted: Boolean get() = seconds != null && confidence >= TRUSTED_CONFIDENCE

    companion object {
        const val TRUSTED_CONFIDENCE = 0.5
        val UNKNOWN = EtaEstimate(seconds = null, confidence = 0.0, speedMps = null)
    }
}

/** Why an alert was triggered, persisted with alert events for transparency. */
enum class AlertTrigger { DISTANCE, ETA, GEOFENCE }

enum class SignalState {
    /** Waiting for a first usable fix. */
    ACQUIRING,
    OK,

    /** Fixes are arriving but accuracy is poor. */
    WEAK,

    /** No usable fix for longer than the signal-loss timeout. */
    LOST,
}
