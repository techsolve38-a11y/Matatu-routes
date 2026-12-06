package com.destinationalert.domain.engine

import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.EtaEstimate
import com.destinationalert.domain.model.LocationQuality
import com.destinationalert.domain.model.RemainingDistance
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Estimates time of arrival from *actual progress* towards the destination, optionally blended
 * with a routing-service prior.
 *
 * "Progress speed" is the rate at which the remaining distance shrinks over a sliding window.
 * Unlike instantaneous GPS speed it naturally includes matatu stops, traffic and detours.
 *
 * Every estimate carries a confidence score. Alerts only use ETAs at or above
 * [EtaEstimate.TRUSTED_CONFIDENCE]; below that the app relies on distance thresholds and the UI
 * marks the ETA as approximate or unavailable.
 *
 * Stateful: one instance per journey.
 */
class EtaEstimator(
    /** Speed expected by the routing service for this journey (route distance / duration). */
    private val priorSpeedMps: Double? = null,
    private val windowMillis: Long = 5 * 60_000L,
    private val minObservationMillis: Long = 60_000L,
    private val fullConfidenceObservationMillis: Long = 180_000L,
    private val stationarySpeedMps: Double = 0.5,
    /** Typical road distance / straight-line distance ratio, applied to priors only. */
    private val detourFactor: Double = 1.3,
) {
    private data class Obs(val t: Long, val remaining: Double, val speed: Double)

    private val history = ArrayDeque<Obs>()
    private var lastKind: DistanceKind? = null

    fun reset() {
        history.clear()
        lastKind = null
    }

    fun update(
        timestampMillis: Long,
        remaining: RemainingDistance,
        groundSpeedMps: Double,
        quality: LocationQuality,
    ): EtaEstimate {
        if (lastKind != remaining.kind) {
            // Remaining distance is not comparable across kinds (route vs straight-line).
            history.clear()
            lastKind = remaining.kind
        }
        history.addLast(Obs(timestampMillis, remaining.meters, groundSpeedMps))
        while (history.size > 2 && timestampMillis - history.first().t > windowMillis) history.removeFirst()

        val span = timestampMillis - history.first().t
        val progressSpeed: Double? = if (span >= minObservationMillis) {
            (history.first().remaining - remaining.meters) / (span / 1000.0)
        } else null

        val prior = priorSpeedMps?.let { if (remaining.kind == DistanceKind.STRAIGHT_LINE) it / detourFactor else it }

        val kindFactor = if (remaining.kind == DistanceKind.ROUTE) 1.0 else 0.7
        val accuracyFactor = when (quality) {
            LocationQuality.GOOD -> 1.0
            LocationQuality.FAIR -> 0.8
            LocationQuality.POOR -> 0.4
        }

        if (progressSpeed == null) {
            // Not enough observation yet: only a prior-based estimate, never trusted for alerts.
            if (prior == null || prior <= stationarySpeedMps) return EtaEstimate.UNKNOWN
            return EtaEstimate(
                seconds = etaSeconds(remaining.meters, prior),
                confidence = 0.35 * kindFactor * accuracyFactor,
                speedMps = prior,
            )
        }

        val observedWeight = min(1.0, span.toDouble() / windowMillis)
        val speed = if (prior != null) observedWeight * progressSpeed + (1 - observedWeight) * prior else progressSpeed

        if (speed <= stationarySpeedMps) {
            // Stationary, in a jam, or moving away: an ETA would be misleading.
            return EtaEstimate(seconds = null, confidence = 0.0, speedMps = max(0.0, speed))
        }

        val observationFactor = min(1.0, span.toDouble() / fullConfidenceObservationMillis)
        val confidence = (observationFactor * kindFactor * accuracyFactor * stabilityFactor()).coerceIn(0.0, 1.0)
        return EtaEstimate(seconds = etaSeconds(remaining.meters, speed), confidence = confidence, speedMps = speed)
    }

    /** 1.0 for steady movement, falling towards 0.5 as speed becomes erratic (stop-go traffic). */
    private fun stabilityFactor(): Double {
        if (history.size < 3) return 0.8
        val speeds = history.map { it.speed }
        val mean = speeds.average()
        if (mean < 0.1) return 0.5
        val sd = sqrt(speeds.sumOf { (it - mean) * (it - mean) } / speeds.size)
        val cv = sd / mean
        return 0.5 + 0.5 / (1.0 + cv)
    }

    private fun etaSeconds(meters: Double, speedMps: Double): Long =
        min(MAX_ETA_SECONDS.toDouble(), meters / speedMps).roundToLong()

    companion object {
        const val MAX_ETA_SECONDS = 24 * 3600L
    }
}
