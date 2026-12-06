package com.destinationalert.domain.engine

import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertTrigger
import com.destinationalert.domain.model.EtaEstimate
import com.destinationalert.domain.model.FilteredLocation
import com.destinationalert.domain.model.RemainingDistance

data class AlertDecision(
    val level: AlertLevel,
    val trigger: AlertTrigger,
    val remainingMeters: Double,
    val etaSeconds: Long?,
    val timestampMillis: Long,
    /** Lower levels that were skipped because this more urgent one fired first. */
    val superseded: Set<AlertLevel>,
)

/**
 * Decides when each alert level fires.
 *
 * Guarantees:
 *  * Each level fires at most once per journey (also across service restarts, via [alreadyHandled]).
 *  * Alerts only fire while the journey is [JourneyStatus.ACTIVE].
 *  * A level needs [confirmationsFor] consecutive qualifying fixes. FINAL always needs >= 2, so a
 *    single (possibly drifting) GPS reading can never trigger the arrival alarm.
 *  * Fixes with accuracy worse than [maxAccuracyForAlertMeters] neither confirm nor reset a streak.
 *  * ETA conditions are only honoured when the estimate is trusted (confidence-scored).
 *  * If several levels qualify at once only the most urgent fires; lesser ones are superseded so
 *    the passenger is not hit with three alarms back to back. A confirmed lesser level is held
 *    back while a more urgent level is qualifying but still awaiting confirmation.
 */
class AlertEngine(
    private val config: AlertConfig,
    alreadyHandled: Set<AlertLevel> = emptySet(),
    private val maxAccuracyForAlertMeters: Float = 100f,
    private val confirmationsFor: (AlertLevel) -> Int = ::defaultConfirmations,
) {
    private val handled = alreadyHandled.toMutableSet()
    private val streaks = mutableMapOf<AlertLevel, Int>()

    val handledLevels: Set<AlertLevel> get() = handled.toSet()

    fun evaluate(
        status: JourneyStatus,
        location: FilteredLocation,
        remaining: RemainingDistance,
        eta: EtaEstimate,
    ): AlertDecision? {
        if (status != JourneyStatus.ACTIVE) {
            streaks.clear()
            return null
        }
        if (location.accuracyMeters > maxAccuracyForAlertMeters) return null

        var fire: Pair<AlertLevel, AlertTrigger>? = null
        var moreUrgentPending = false
        for (level in AlertLevel.entries) {
            val threshold = config.threshold(level)
            if (threshold == null || !threshold.enabled || level in handled) {
                streaks.remove(level)
                continue
            }
            val byDistance = remaining.meters <= threshold.distanceMeters
            val byEta = config.etaAlertsEnabled && threshold.etaSeconds != null &&
                eta.isTrusted && eta.seconds!! <= threshold.etaSeconds
            if (byDistance || byEta) {
                val streak = (streaks[level] ?: 0) + 1
                streaks[level] = streak
                if (streak >= confirmationsFor(level).coerceAtLeast(minConfirmations(level))) {
                    // Iterating from least to most urgent, so the last match wins.
                    fire = level to if (byDistance) AlertTrigger.DISTANCE else AlertTrigger.ETA
                    moreUrgentPending = false
                } else if (fire != null) {
                    // A more urgent level is qualifying but not yet confirmed: hold the lesser
                    // alert one more fix so the passenger gets a single, correct alert.
                    moreUrgentPending = true
                }
            } else {
                streaks[level] = 0
            }
        }
        val (level, trigger) = fire ?: return null
        if (moreUrgentPending) return null
        val superseded = AlertLevel.entries.filter { it < level && it !in handled && config.threshold(it)?.enabled == true }.toSet()
        handled += superseded
        handled += level
        streaks.remove(level)
        superseded.forEach { streaks.remove(it) }
        return AlertDecision(level, trigger, remaining.meters, eta.seconds, location.timestampMillis, superseded)
    }

    /**
     * The OS geofencing service reported entry into the zone for [level]. Geofence transitions
     * are already debounced by the platform, so they act as an independent confirmation — used
     * mainly when the location service was killed by aggressive battery management.
     */
    fun onGeofenceEntered(level: AlertLevel, status: JourneyStatus, timestampMillis: Long, remainingMeters: Double): AlertDecision? {
        if (status != JourneyStatus.ACTIVE || level in handled) return null
        if (config.threshold(level)?.enabled != true) return null
        val superseded = AlertLevel.entries.filter { it < level && it !in handled && config.threshold(it)?.enabled == true }.toSet()
        handled += superseded
        handled += level
        return AlertDecision(level, AlertTrigger.GEOFENCE, remainingMeters, null, timestampMillis, superseded)
    }

    companion object {
        fun defaultConfirmations(level: AlertLevel): Int = when (level) {
            AlertLevel.EARLY -> 1
            AlertLevel.PREPARE -> 2
            AlertLevel.FINAL -> 2
        }

        private fun minConfirmations(level: AlertLevel) = if (level == AlertLevel.FINAL) 2 else 1
    }
}
