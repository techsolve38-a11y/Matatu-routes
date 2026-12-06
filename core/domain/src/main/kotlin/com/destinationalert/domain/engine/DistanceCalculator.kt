package com.destinationalert.domain.engine

import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.RemainingDistance
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geodesic helpers. Straight-line distances use the haversine formula on a spherical Earth,
 * which is accurate to ~0.5% — far better than consumer GPS.
 *
 * Straight-line distance is always <= real travel distance. The engine therefore never treats it
 * as the remaining *travel* distance: it is labelled [DistanceKind.STRAIGHT_LINE] so that callers
 * (ETA, UI) can account for it.
 */
class DistanceCalculator @Inject constructor() {

    fun straightLineMeters(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = a.latitude.toRadians()
        val lat2 = b.latitude.toRadians()
        val dLat = lat2 - lat1
        val dLon = (b.longitude - a.longitude).toRadians()
        val h = sin(dLat / 2).let { it * it } + cos(lat1) * cos(lat2) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(h)))
    }

    /** Initial bearing from [from] to [to], degrees in [0, 360). */
    fun bearingDegrees(from: GeoPoint, to: GeoPoint): Double {
        val lat1 = from.latitude.toRadians()
        val lat2 = to.latitude.toRadians()
        val dLon = (to.longitude - from.longitude).toRadians()
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (atan2(y, x).toDegrees() + 360.0) % 360.0
    }

    /** Total length of a polyline in metres. */
    fun polylineLengthMeters(points: List<GeoPoint>): Double =
        points.zipWithNext { a, b -> straightLineMeters(a, b) }.sum()

    /**
     * Remaining distance. When a route match is available and the passenger is on the route the
     * along-route remainder is used; otherwise the straight-line distance is returned and
     * labelled as such.
     */
    fun remaining(current: GeoPoint, destination: GeoPoint, routeMatch: RouteMatch?): RemainingDistance =
        if (routeMatch != null && routeMatch.onRoute) {
            // The route may end slightly short of the exact pin; add that final gap.
            RemainingDistance(routeMatch.remainingRouteMeters + routeMatch.routeEndToDestinationMeters, DistanceKind.ROUTE)
        } else {
            RemainingDistance(straightLineMeters(current, destination), DistanceKind.STRAIGHT_LINE)
        }

    companion object {
        const val EARTH_RADIUS_METERS = 6_371_008.8
    }
}

internal fun Double.toRadians() = this * PI / 180.0
internal fun Double.toDegrees() = this * 180.0 / PI

/**
 * Local equirectangular projection around a reference latitude. Adequate for distances of a few
 * kilometres (route segments, filter maths) where error is well below GPS noise.
 */
internal class LocalProjection(referenceLatitude: Double) {
    private val metersPerDegLat = DistanceCalculator.EARTH_RADIUS_METERS * PI / 180.0
    private val metersPerDegLon = metersPerDegLat * cos(referenceLatitude.toRadians())

    fun toXY(p: GeoPoint): Pair<Double, Double> = Pair(p.longitude * metersPerDegLon, p.latitude * metersPerDegLat)

    fun toGeo(x: Double, y: Double): GeoPoint = GeoPoint(
        latitude = (y / metersPerDegLat).coerceIn(-90.0, 90.0),
        longitude = (x / metersPerDegLon).coerceIn(-180.0, 180.0),
    )
}
