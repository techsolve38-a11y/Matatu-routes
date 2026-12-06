package com.destinationalert.domain.engine

import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationSample
import kotlin.random.Random

/**
 * Deterministic GPS route simulator for repeatable journey tests.
 *
 * Moves along [path] following a speed profile and emits a fix every [intervalMillis] with
 * Gaussian-ish noise, and supports stops (traffic / stage pickups), signal gaps (tunnels) and
 * injected spikes (multipath jumps).
 */
class GpsSimulator(
    private val path: List<GeoPoint>,
    private val intervalMillis: Long = 3_000,
    private val noiseMeters: Double = 6.0,
    private val accuracyMeters: Float = 10f,
    seed: Int = 42,
    private val startMillis: Long = 1_700_000_000_000L,
) {
    data class Stop(val atAlongMeters: Double, val durationMillis: Long)
    data class Gap(val fromAlongMeters: Double, val toAlongMeters: Double)
    data class Spike(val atIndex: Int, val northMeters: Double, val eastMeters: Double)

    private val random = Random(seed)
    private val calc = DistanceCalculator()
    private val cumulative = DoubleArray(path.size).also { arr ->
        for (i in 1 until path.size) arr[i] = arr[i - 1] + calc.straightLineMeters(path[i - 1], path[i])
    }
    val totalMeters: Double get() = cumulative.last()

    fun pointAt(along: Double): GeoPoint {
        val d = along.coerceIn(0.0, totalMeters)
        var i = 0
        while (i < path.size - 2 && cumulative[i + 1] < d) i++
        val segLen = cumulative[i + 1] - cumulative[i]
        val t = if (segLen == 0.0) 0.0 else (d - cumulative[i]) / segLen
        return GeoPoint(
            path[i].latitude + t * (path[i + 1].latitude - path[i].latitude),
            path[i].longitude + t * (path[i + 1].longitude - path[i].longitude),
        )
    }

    /** Emits fixes travelling at [speedMps] (or the result of [speedAt]) from start to end of the path. */
    fun run(
        speedMps: Double = 12.0,
        speedAt: ((Double) -> Double)? = null,
        stops: List<Stop> = emptyList(),
        gaps: List<Gap> = emptyList(),
        spikes: List<Spike> = emptyList(),
        stopAtMeters: Double = totalMeters,
    ): List<Pair<Double, LocationSample>> {
        val out = ArrayList<Pair<Double, LocationSample>>()
        var along = 0.0
        var t = startMillis
        var index = 0
        val pendingStops = stops.sortedBy { it.atAlongMeters }.toMutableList()
        var stoppedUntil = -1L
        val end = minOf(stopAtMeters, totalMeters)
        while (true) {
            val inGap = gaps.any { along in it.fromAlongMeters..it.toAlongMeters }
            val stopping = t < stoppedUntil
            val speed = if (stopping) 0.0 else (speedAt?.invoke(along) ?: speedMps)
            if (!inGap) {
                var p = pointAt(along).offsetMeters(gaussian() * noiseMeters, gaussian() * noiseMeters)
                spikes.firstOrNull { it.atIndex == index }?.let { p = p.offsetMeters(it.northMeters, it.eastMeters) }
                out += along to LocationSample(p, accuracyMeters, speed.toFloat(), null, t)
                index++
            }
            t += intervalMillis
            if (!stopping) {
                along += speed * intervalMillis / 1000.0
                val next = pendingStops.firstOrNull()
                if (next != null && along >= next.atAlongMeters) {
                    stoppedUntil = t + next.durationMillis
                    pendingStops.removeAt(0)
                }
            }
            if (out.isNotEmpty() && out.last().first >= end) break
            if (along > end) along = end
            if (t - startMillis > 6 * 3_600_000L) error("Simulation did not terminate")
        }
        return out
    }

    private fun gaussian(): Double = (random.nextDouble() + random.nextDouble() + random.nextDouble() - 1.5) * 2.0 / 1.5

    companion object {
        /** Approximate Nairobi CBD (Kencom) → Westlands corridor along Uhuru Highway / Waiyaki Way. */
        val NAIROBI_CBD_TO_WESTLANDS = listOf(
            GeoPoint(-1.28640, 36.82500),
            GeoPoint(-1.28420, 36.82110),
            GeoPoint(-1.28060, 36.81750),
            GeoPoint(-1.27620, 36.81440),
            GeoPoint(-1.27280, 36.81230),
            GeoPoint(-1.26930, 36.81050),
            GeoPoint(-1.26760, 36.80780),
            GeoPoint(-1.26600, 36.80300),
        )

        /** A straight eastbound 10 km line at the equator latitude of Nairobi. */
        fun straightEast(km: Double, origin: GeoPoint = GeoPoint(-1.3, 36.7)): List<GeoPoint> =
            listOf(origin, origin.offsetMeters(0.0, km * 1000))
    }
}
