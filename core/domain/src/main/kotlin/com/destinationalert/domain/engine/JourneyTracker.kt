package com.destinationalert.domain.engine

import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.EtaEstimate
import com.destinationalert.domain.model.FilteredLocation
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationQuality
import com.destinationalert.domain.model.LocationSample
import com.destinationalert.domain.model.RemainingDistance
import com.destinationalert.domain.model.Route
import com.destinationalert.domain.model.SignalState

data class JourneyProgress(
    val status: JourneyStatus,
    val remaining: RemainingDistance?,
    val eta: EtaEstimate,
    val signal: SignalState,
    val lastLocation: FilteredLocation?,
    val routeDeviated: Boolean,
    val sampling: SamplingConfig,
)

data class TrackerUpdate(
    val progress: JourneyProgress,
    val alert: AlertDecision? = null,
    val rejected: RejectReason? = null,
    /** Emitted once per signal-loss episode when the passenger was already close to the stop. */
    val signalLostWarning: Boolean = false,
)

/**
 * The Journey Intelligence pipeline for one journey:
 *
 * raw fix → [LocationFilter] → [RouteMatcher] → [DistanceCalculator] → [EtaEstimator]
 *        → [AlertEngine] → [JourneyStateMachine]
 *
 * Pure Kotlin with no Android or clock dependencies (time comes from the fixes and from
 * [onTick]), so whole journeys can be replayed deterministically in unit tests.
 */
class JourneyTracker(
    private val destination: GeoPoint,
    private val alertConfig: AlertConfig,
    route: Route?,
    initialStatus: JourneyStatus = JourneyStatus.PLANNED,
    alreadyHandled: Set<AlertLevel> = emptySet(),
    private val distanceCalculator: DistanceCalculator = DistanceCalculator(),
    private val signalLossTimeoutMillis: Long = 45_000,
) {
    var status: JourneyStatus = initialStatus
        private set

    private val filter = LocationFilter(distanceCalculator)
    private val routeMatcher = route?.let { RouteMatcher(it, destination, distanceCalculator) }
    private val etaEstimator = EtaEstimator(priorSpeedMps = route?.let(::priorSpeed))
    private val alertEngine = AlertEngine(alertConfig, alreadyHandled)
    private val samplingPolicy = SamplingPolicy(alertConfig)

    private var lastLocation: FilteredLocation? = null
    private var lastRemaining: RemainingDistance? = null
    private var lastEta: EtaEstimate = EtaEstimate.UNKNOWN
    private var deviated = false
    private var consecutiveInaccurate = 0
    private var signalLostWarned = false

    val handledLevels: Set<AlertLevel> get() = alertEngine.handledLevels

    fun apply(event: JourneyEvent): TransitionResult {
        val result = JourneyStateMachine.transition(status, event)
        if (result is TransitionResult.Moved) {
            status = result.to
            if (event == JourneyEvent.RESUME) {
                // Progress history from before the pause is not representative.
                etaEstimator.reset()
            }
        }
        return result
    }

    fun onLocation(sample: LocationSample): TrackerUpdate {
        val result = filter.process(sample)
        if (result is FilterResult.Rejected) {
            if (result.reason == RejectReason.INACCURATE) consecutiveInaccurate++
            return TrackerUpdate(progress(nowMillis = sample.timestampMillis), rejected = result.reason)
        }
        consecutiveInaccurate = 0
        signalLostWarned = false
        val location = (result as FilterResult.Accepted).location
        lastLocation = location

        val match = routeMatcher?.match(location)
        deviated = match?.deviated ?: false
        val remaining = distanceCalculator.remaining(location.point, destination, match)
        lastRemaining = remaining
        lastEta = etaEstimator.update(location.timestampMillis, remaining, location.speedMps.toDouble(), location.quality)

        val decision = alertEngine.evaluate(status, location, remaining, lastEta)
        if (decision?.level == AlertLevel.FINAL) apply(JourneyEvent.ARRIVAL_DETECTED)
        return TrackerUpdate(progress(nowMillis = location.timestampMillis), alert = decision)
    }

    /** Called periodically (e.g. every 15 s) so signal loss is detected even when no fixes arrive. */
    fun onTick(nowMillis: Long): TrackerUpdate {
        val progress = progress(nowMillis)
        var warn = false
        if (progress.signal == SignalState.LOST && status == JourneyStatus.ACTIVE && !signalLostWarned) {
            val prepare = alertConfig.threshold(AlertLevel.PREPARE)?.distanceMeters ?: 1_000
            val remaining = lastRemaining?.meters
            if (remaining != null && remaining <= prepare * 2) {
                warn = true
                signalLostWarned = true
            }
        }
        return TrackerUpdate(progress, signalLostWarning = warn)
    }

    fun onGeofenceEntered(level: AlertLevel, nowMillis: Long): AlertDecision? {
        val remaining = lastRemaining?.meters ?: (alertConfig.threshold(level)?.distanceMeters?.toDouble() ?: 0.0)
        val decision = alertEngine.onGeofenceEntered(level, status, nowMillis, remaining)
        if (decision?.level == AlertLevel.FINAL) apply(JourneyEvent.ARRIVAL_DETECTED)
        return decision
    }

    private fun progress(nowMillis: Long): JourneyProgress {
        val loc = lastLocation
        val signal = when {
            loc == null -> if (consecutiveInaccurate > 0) SignalState.WEAK else SignalState.ACQUIRING
            nowMillis - loc.timestampMillis > signalLossTimeoutMillis -> SignalState.LOST
            consecutiveInaccurate >= 3 || loc.quality == LocationQuality.POOR -> SignalState.WEAK
            else -> SignalState.OK
        }
        return JourneyProgress(
            status = status,
            remaining = lastRemaining,
            eta = lastEta,
            signal = signal,
            lastLocation = loc,
            routeDeviated = deviated,
            sampling = samplingPolicy.configFor(lastRemaining?.meters, lastEta, loc?.speedMps?.toDouble()),
        )
    }

    private fun priorSpeed(route: Route): Double? {
        val duration = route.durationSeconds ?: return null
        if (duration <= 0) return null
        val distance = route.distanceMeters ?: distanceCalculator.polylineLengthMeters(route.points)
        return distance / duration
    }
}
