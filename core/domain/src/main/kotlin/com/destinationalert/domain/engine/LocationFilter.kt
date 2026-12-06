package com.destinationalert.domain.engine

import com.destinationalert.domain.model.FilteredLocation
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationQuality
import com.destinationalert.domain.model.LocationSample
import kotlin.math.max

sealed interface FilterResult {
    data class Accepted(val location: FilteredLocation) : FilterResult
    data class Rejected(val reason: RejectReason) : FilterResult
}

enum class RejectReason { INACCURATE, OUT_OF_ORDER, IMPLAUSIBLE_JUMP }

/**
 * Validates and smooths raw fixes before they reach distance/alert logic.
 *
 *  * Fixes with accuracy worse than [maxAcceptedAccuracyMeters] are rejected.
 *  * Duplicate / out-of-order fixes are rejected.
 *  * Sudden jumps that would require an implausible speed (after allowing for both fixes'
 *    accuracy radii) are rejected. If [jumpResetCount] consecutive jumps agree with each other
 *    the filter assumes its previous state was wrong and re-anchors.
 *  * Accepted fixes are smoothed with a 1-D Kalman filter per axis whose process noise scales
 *    with speed, so stationary drift is damped while a moving vehicle is tracked without lag.
 *
 * Stateful: one instance per journey.
 */
class LocationFilter(
    private val distanceCalculator: DistanceCalculator,
    private val maxAcceptedAccuracyMeters: Float = 250f,
    /** ~200 km/h: above any matatu, bus, commuter train or coach on Kenyan roads. */
    private val maxPlausibleSpeedMps: Double = 55.0,
    private val jumpResetCount: Int = 3,
    private val assumedAccuracyWhenUnknown: Float = 50f,
) {
    private var last: FilteredLocation? = null
    private var projection: LocalProjection? = null
    private var x = 0.0
    private var y = 0.0
    private var variance = -1.0
    private val pendingJumps = ArrayList<LocationSample>()

    fun reset() {
        last = null
        projection = null
        variance = -1.0
        pendingJumps.clear()
    }

    fun process(sample: LocationSample): FilterResult {
        val accuracy = sample.accuracyMeters ?: assumedAccuracyWhenUnknown
        if (accuracy > maxAcceptedAccuracyMeters) return FilterResult.Rejected(RejectReason.INACCURATE)

        val previous = last
        if (previous != null) {
            if (sample.timestampMillis <= previous.timestampMillis) return FilterResult.Rejected(RejectReason.OUT_OF_ORDER)
            val dtSec = (sample.timestampMillis - previous.timestampMillis) / 1000.0
            val rawDistance = distanceCalculator.straightLineMeters(previous.point, sample.point)
            val unexplained = max(0.0, rawDistance - accuracy - previous.accuracyMeters)
            if (unexplained / dtSec > maxPlausibleSpeedMps) {
                if (!isConsistentWithPendingJumps(sample)) pendingJumps.clear()
                pendingJumps += sample
                if (pendingJumps.size < jumpResetCount) return FilterResult.Rejected(RejectReason.IMPLAUSIBLE_JUMP)
                // Several consecutive fixes agree on the new position: our previous anchor was wrong.
                reset()
                return accept(sample, accuracy, previous = null)
            }
        }
        pendingJumps.clear()
        return accept(sample, accuracy, previous)
    }

    private fun isConsistentWithPendingJumps(sample: LocationSample): Boolean {
        val lastJump = pendingJumps.lastOrNull() ?: return true
        val dtSec = max(1.0, (sample.timestampMillis - lastJump.timestampMillis) / 1000.0)
        val d = distanceCalculator.straightLineMeters(lastJump.point, sample.point)
        val acc = (sample.accuracyMeters ?: assumedAccuracyWhenUnknown) + (lastJump.accuracyMeters ?: assumedAccuracyWhenUnknown)
        return max(0.0, d - acc) / dtSec <= maxPlausibleSpeedMps
    }

    private fun accept(sample: LocationSample, accuracy: Float, previous: FilteredLocation?): FilterResult {
        val proj = projection ?: LocalProjection(sample.point.latitude).also { projection = it }
        val (mx, my) = proj.toXY(sample.point)
        val reportedSpeed = sample.speedMps?.takeIf { it >= 0f && it <= maxPlausibleSpeedMps }

        if (previous == null || variance < 0) {
            x = mx
            y = my
            variance = (accuracy * accuracy).toDouble()
        } else {
            val dtSec = (sample.timestampMillis - previous.timestampMillis) / 1000.0
            // Process noise: how far we expect the true position to wander per second.
            val q = max(3.0, (reportedSpeed ?: previous.speedMps).toDouble())
            variance += dtSec * q * q
            val k = variance / (variance + accuracy * accuracy)
            x += k * (mx - x)
            y += k * (my - y)
            variance *= (1 - k)
        }
        val smoothed = proj.toGeo(x, y)

        val speed: Float = reportedSpeed ?: previous?.let {
            val dtSec = (sample.timestampMillis - it.timestampMillis) / 1000.0
            (distanceCalculator.straightLineMeters(it.point, smoothed) / dtSec).toFloat()
        } ?: 0f

        val bearing = sample.bearingDegrees ?: previous?.let { prev ->
            if (distanceCalculator.straightLineMeters(prev.point, smoothed) > 5.0) {
                distanceCalculator.bearingDegrees(prev.point, smoothed).toFloat()
            } else prev.bearingDegrees
        }

        val filtered = FilteredLocation(
            point = smoothed,
            rawPoint = sample.point,
            accuracyMeters = accuracy,
            speedMps = speed,
            bearingDegrees = bearing,
            timestampMillis = sample.timestampMillis,
            quality = qualityFor(accuracy),
        )
        last = filtered
        return FilterResult.Accepted(filtered)
    }

    companion object {
        fun qualityFor(accuracyMeters: Float): LocationQuality = when {
            accuracyMeters <= 25f -> LocationQuality.GOOD
            accuracyMeters <= 75f -> LocationQuality.FAIR
            else -> LocationQuality.POOR
        }
    }
}

/** Convenience for tests and simulations. */
fun GeoPoint.offsetMeters(northMeters: Double, eastMeters: Double): GeoPoint {
    val proj = LocalProjection(latitude)
    val (x, y) = proj.toXY(this)
    return proj.toGeo(x + eastMeters, y + northMeters)
}
