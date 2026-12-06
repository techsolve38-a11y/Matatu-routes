package com.destinationalert.location

import com.destinationalert.domain.engine.DistanceCalculator
import com.destinationalert.domain.engine.SamplingConfig
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationSample
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.math.max

/**
 * DEVELOPER TOOL (debug builds only): drives a journey along a straight line from [start] to
 * [end] at [speedMps], compressed in time by [timeScale]. It exists so the full alert pipeline
 * (service, notifications, audio, lock screen) can be demonstrated without travelling.
 * It is always labelled "Simulation" in the UI and never used in release builds.
 */
class SimulatedLocationProvider(
    private val start: GeoPoint,
    private val end: GeoPoint,
    private val speedMps: Double = 12.0,
    private val timeScale: Double = 10.0,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val calc = DistanceCalculator()

    fun updates(config: SamplingConfig): Flow<LocationSample> = flow {
        val total = calc.straightLineMeters(start, end)
        val stepMillis = max(1_000L, config.intervalMillis)
        var travelled = 0.0
        val startWall = clock()
        var simTime = startWall
        while (travelled <= total + 50) {
            val f = (travelled / total).coerceAtMost(1.0)
            val p = GeoPoint(
                start.latitude + f * (end.latitude - start.latitude),
                start.longitude + f * (end.longitude - start.longitude),
            )
            emit(LocationSample(p, accuracyMeters = 8f, speedMps = speedMps.toFloat(), bearingDegrees = null, timestampMillis = simTime))
            delay((stepMillis / timeScale).toLong())
            simTime += stepMillis
            travelled += speedMps * stepMillis / 1000.0
        }
    }
}
