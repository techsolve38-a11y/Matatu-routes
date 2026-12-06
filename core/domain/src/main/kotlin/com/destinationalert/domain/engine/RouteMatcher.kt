package com.destinationalert.domain.engine

import com.destinationalert.domain.model.FilteredLocation
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.Route
import kotlin.math.max
import kotlin.math.sqrt

data class RouteMatch(
    val segmentIndex: Int,
    val projectedPoint: GeoPoint,
    val distanceFromRouteMeters: Double,
    val distanceAlongRouteMeters: Double,
    val remainingRouteMeters: Double,
    /** Gap between the route's last point and the destination pin. */
    val routeEndToDestinationMeters: Double,
    /** True while the passenger is considered to be following the route (with hysteresis). */
    val onRoute: Boolean,
    /** True when the passenger has been off-route long enough to count as a deviation. */
    val deviated: Boolean,
)

/**
 * Matches filtered locations onto a route polyline.
 *
 * Vehicles in Kenya frequently deviate from the "expected" route (diversions, stage detours,
 * traffic short-cuts), so the matcher never forces the passenger onto the route: once
 * [deviationConfirmations] consecutive fixes are further than the tolerance, the match is
 * reported as deviated and the caller falls back to straight-line distance. Re-joining requires
 * [rejoinConfirmations] consecutive on-route fixes.
 *
 * One instance per journey; it is stateful.
 */
class RouteMatcher(
    route: Route,
    destination: GeoPoint,
    private val distanceCalculator: DistanceCalculator,
    private val baseToleranceMeters: Double = 60.0,
    private val deviationConfirmations: Int = 3,
    private val rejoinConfirmations: Int = 2,
    /** Penalty applied to candidate segments far behind the last match, to avoid snapping backwards. */
    private val backwardPenaltyMeters: Double = 80.0,
) {
    private val points = route.points
    private val projection = LocalProjection(points.first().latitude)
    private val xy = points.map { projection.toXY(it) }

    /** cumulative[i] = distance along the route from the start to point i. */
    private val cumulative: DoubleArray = DoubleArray(points.size).also { arr ->
        for (i in 1 until points.size) arr[i] = arr[i - 1] + distanceCalculator.straightLineMeters(points[i - 1], points[i])
    }
    val totalLengthMeters: Double get() = cumulative.last()
    private val routeEndToDestination = distanceCalculator.straightLineMeters(points.last(), destination)

    private var lastAlong: Double? = null
    private var offRouteStreak = 0
    private var onRouteStreak = 0
    private var deviated = false

    fun match(location: FilteredLocation): RouteMatch {
        val (px, py) = projection.toXY(location.point)
        var bestCost = Double.MAX_VALUE
        var bestIndex = 0
        var bestT = 0.0
        var bestDist = 0.0
        for (i in 0 until points.size - 1) {
            val (ax, ay) = xy[i]
            val (bx, by) = xy[i + 1]
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
            val cx = ax + t * dx
            val cy = ay + t * dy
            val dist = sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy))
            val along = cumulative[i] + t * (cumulative[i + 1] - cumulative[i])
            val behind = lastAlong?.let { it - along } ?: 0.0
            val cost = dist + if (behind > 200.0) backwardPenaltyMeters else 0.0
            if (cost < bestCost) {
                bestCost = cost
                bestIndex = i
                bestT = t
                bestDist = dist
            }
        }
        val (ax, ay) = xy[bestIndex]
        val (bx, by) = xy[bestIndex + 1]
        val projected = projection.toGeo(ax + bestT * (bx - ax), ay + bestT * (by - ay))
        val along = cumulative[bestIndex] + bestT * (cumulative[bestIndex + 1] - cumulative[bestIndex])

        val tolerance = max(baseToleranceMeters, location.accuracyMeters * 1.5)
        val withinTolerance = bestDist <= tolerance
        if (withinTolerance) {
            onRouteStreak++
            offRouteStreak = 0
            if (deviated && onRouteStreak >= rejoinConfirmations) deviated = false
        } else {
            offRouteStreak++
            onRouteStreak = 0
            if (offRouteStreak >= deviationConfirmations) deviated = true
        }
        val onRoute = !deviated && (withinTolerance || offRouteStreak < deviationConfirmations)
        if (onRoute) lastAlong = along

        return RouteMatch(
            segmentIndex = bestIndex,
            projectedPoint = projected,
            distanceFromRouteMeters = bestDist,
            distanceAlongRouteMeters = along,
            remainingRouteMeters = (totalLengthMeters - along).coerceAtLeast(0.0),
            routeEndToDestinationMeters = routeEndToDestination,
            onRoute = onRoute,
            deviated = deviated,
        )
    }
}
