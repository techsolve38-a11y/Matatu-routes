package com.destinationalert.domain.engine

import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.EtaEstimate
import kotlin.math.max

enum class LocationPriority { HIGH_ACCURACY, BALANCED }

data class SamplingConfig(
    val intervalMillis: Long,
    val minIntervalMillis: Long,
    val priority: LocationPriority,
) {
    companion object {
        val ACQUIRING = SamplingConfig(intervalMillis = 4_000, minIntervalMillis = 2_000, priority = LocationPriority.HIGH_ACCURACY)
    }
}

/**
 * Adaptive GPS sampling: sample rarely while far away (saves battery on long coach trips) and
 * densely when approaching the destination, where alert timing matters.
 *
 * Results are bucketed so the location request is only re-issued when the bucket changes.
 */
class SamplingPolicy(private val alertConfig: AlertConfig) {

    /** Distance inside which we always sample at the highest rate. */
    private val nearMeters: Double = max(3_000.0, (alertConfig.threshold(AlertLevel.EARLY)?.distanceMeters ?: 2_000) * 1.5)

    fun configFor(remainingMeters: Double?, eta: EtaEstimate, speedMps: Double?): SamplingConfig {
        if (remainingMeters == null) return SamplingConfig.ACQUIRING
        val etaSoon = eta.isTrusted && eta.seconds!! <= 12 * 60
        val stationary = speedMps != null && speedMps < 0.5
        return when {
            remainingMeters <= nearMeters || etaSoon -> SamplingConfig(3_000, 1_000, LocationPriority.HIGH_ACCURACY)
            remainingMeters <= 10_000 -> SamplingConfig(8_000, 4_000, LocationPriority.HIGH_ACCURACY)
            remainingMeters <= 30_000 -> SamplingConfig(if (stationary) 30_000 else 15_000, 8_000, LocationPriority.HIGH_ACCURACY)
            else -> SamplingConfig(if (stationary) 60_000 else 30_000, 15_000, LocationPriority.BALANCED)
        }
    }
}
