package com.destinationalert.domain.engine

import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.Route
import com.destinationalert.domain.model.SignalState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * End-to-end replays of simulated journeys through the full Journey Intelligence pipeline.
 */
class JourneyTrackerSimulationTest {
    private val calc = DistanceCalculator()

    private data class Fired(val level: AlertLevel, val trueRemaining: Double)

    private fun replay(
        tracker: JourneyTracker,
        samples: List<Pair<Double, com.destinationalert.domain.model.LocationSample>>,
        totalMeters: Double,
    ): List<Fired> {
        val fired = mutableListOf<Fired>()
        samples.forEach { (along, s) ->
            tracker.onLocation(s).alert?.let { fired += Fired(it.level, totalMeters - along) }
        }
        return fired
    }

    @Test
    fun `nairobi cbd to westlands without route fires all three alerts in order before arrival`() {
        val path = GpsSimulator.NAIROBI_CBD_TO_WESTLANDS
        val sim = GpsSimulator(path)
        val destination = path.last()
        // Expand the defaults to a short urban trip.
        val tracker = JourneyTracker(destination, AlertConfig.DEFAULT, route = null)
        tracker.apply(JourneyEvent.START)
        val fired = replay(tracker, sim.run(speedMps = 9.0), sim.totalMeters)

        assertThat(fired.map { it.level }).containsExactly(AlertLevel.EARLY, AlertLevel.PREPARE, AlertLevel.FINAL).inOrder()
        val final = fired.last()
        // Straight-line distance <= road distance, so alerts can only be early, never late.
        // FINAL is "300 m OR 90 s": at 9 m/s a trusted ETA may fire it up to ~810 m out.
        assertThat(final.trueRemaining).isGreaterThan(150.0)
        assertThat(final.trueRemaining).isAtMost(900.0)
        assertThat(tracker.status).isEqualTo(JourneyStatus.ARRIVED)
    }

    @Test
    fun `route based journey reports route distance and fires final within threshold window`() {
        val origin = GeoPoint(-1.3, 36.7)
        val path = listOf(origin, origin.offsetMeters(0.0, 6000.0), origin.offsetMeters(3000.0, 6000.0))
        val route = Route(path, durationSeconds = 900, distanceMeters = 9000.0)
        val sim = GpsSimulator(path)
        val tracker = JourneyTracker(path.last(), AlertConfig.DEFAULT, route)
        tracker.apply(JourneyEvent.START)

        val samples = sim.run(speedMps = 12.0)
        val first = tracker.onLocation(samples.first().second)
        assertThat(first.progress.remaining!!.kind).isEqualTo(DistanceKind.ROUTE)
        assertThat(first.progress.remaining!!.meters).isWithin(50.0).of(9000.0)

        val fired = replay(tracker, samples.drop(1), sim.totalMeters)
        assertThat(fired.map { it.level }).containsExactly(AlertLevel.EARLY, AlertLevel.PREPARE, AlertLevel.FINAL).inOrder()
        val final = fired.single { it.level == AlertLevel.FINAL }
        // FINAL: 300 m or 90 s. At 12 m/s, 90 s is ~1080 m, so a trusted ETA may fire it earlier.
        assertThat(final.trueRemaining).isAtMost(1200.0)
        assertThat(final.trueRemaining).isGreaterThan(150.0)
    }

    @Test
    fun `traffic stop and tunnel gap do not cause missed or duplicate alerts`() {
        val origin = GeoPoint(-1.25, 36.85)
        val path = GpsSimulator.straightEast(8.0, origin)
        val sim = GpsSimulator(path, seed = 3)
        val tracker = JourneyTracker(path.last(), AlertConfig.DEFAULT, route = null)
        tracker.apply(JourneyEvent.START)
        val samples = sim.run(
            speedMps = 11.0,
            stops = listOf(GpsSimulator.Stop(atAlongMeters = 5000.0, durationMillis = 10 * 60_000)),
            // A 600 m tunnel / dead zone spanning the PREPARE threshold.
            gaps = listOf(GpsSimulator.Gap(6700.0, 7300.0)),
        )
        val fired = replay(tracker, samples, sim.totalMeters)
        val levels = fired.map { it.level }
        assertThat(levels).containsNoDuplicates()
        assertThat(levels.first()).isEqualTo(AlertLevel.EARLY)
        assertThat(levels.last()).isEqualTo(AlertLevel.FINAL)
        // The first alert after the tunnel fires on the first fixes out of it (700 m to go). At
        // 11 m/s the trusted ETA is ~64 s, under FINAL's 90 s, so FINAL may supersede PREPARE.
        val afterTunnel = fired.drop(1).first()
        assertThat(afterTunnel.trueRemaining).isAtLeast(600.0)
        assertThat(fired.last().trueRemaining).isGreaterThan(0.0)
    }

    @Test
    fun `a single multipath spike near the destination does not trigger the final alarm`() {
        val origin = GeoPoint(-1.25, 36.85)
        val path = GpsSimulator.straightEast(3.0, origin)
        val dest = path.last()
        val sim = GpsSimulator(path, seed = 11)
        val tracker = JourneyTracker(dest, AlertConfig.DEFAULT, route = null)
        tracker.apply(JourneyEvent.START)
        // Stop well outside the final zone (1.2 km to go), injecting a spike that lands on the destination.
        val samples = sim.run(speedMps = 10.0, stopAtMeters = 1800.0)
        val spikeIndex = samples.size - 3
        val withSpike = samples.mapIndexed { i, (along, s) ->
            if (i == spikeIndex) along to s.copy(point = dest.offsetMeters(10.0, -50.0)) else along to s
        }
        val fired = replay(tracker, withSpike, sim.totalMeters)
        assertThat(fired.map { it.level }).doesNotContain(AlertLevel.FINAL)
        assertThat(tracker.status).isEqualTo(JourneyStatus.ACTIVE)
    }

    @Test
    fun `paused journey does not alert and resumes monitoring`() {
        val origin = GeoPoint(-1.25, 36.85)
        val path = GpsSimulator.straightEast(3.0, origin)
        val sim = GpsSimulator(path)
        val tracker = JourneyTracker(path.last(), AlertConfig.DEFAULT, route = null)
        tracker.apply(JourneyEvent.START)
        tracker.apply(JourneyEvent.PAUSE)
        val samples = sim.run(speedMps = 10.0)
        val (pausedPart, rest) = samples.partition { it.first < 2600.0 }
        assertThat(replay(tracker, pausedPart, sim.totalMeters)).isEmpty()
        tracker.apply(JourneyEvent.RESUME)
        val fired = replay(tracker, rest, sim.totalMeters)
        // Resumed 400 m out: PREPARE (superseding EARLY), then FINAL — never three alarms in a row.
        assertThat(fired.map { it.level }).containsExactly(AlertLevel.PREPARE, AlertLevel.FINAL).inOrder()
    }

    @Test
    fun `signal loss near destination raises one warning`() {
        val origin = GeoPoint(-1.25, 36.85)
        val path = GpsSimulator.straightEast(3.0, origin)
        val sim = GpsSimulator(path)
        val tracker = JourneyTracker(path.last(), AlertConfig.DEFAULT, route = null)
        tracker.apply(JourneyEvent.START)
        val samples = sim.run(speedMps = 10.0, stopAtMeters = 1500.0)
        samples.forEach { tracker.onLocation(it.second) }
        val lastT = samples.last().second.timestampMillis
        val early = tracker.onTick(lastT + 10_000)
        assertThat(early.progress.signal).isEqualTo(SignalState.OK)
        val lost = tracker.onTick(lastT + 60_000)
        assertThat(lost.progress.signal).isEqualTo(SignalState.LOST)
        assertThat(lost.signalLostWarning).isTrue()
        assertThat(tracker.onTick(lastT + 75_000).signalLostWarning).isFalse()
    }

    @Test
    fun `restored tracker does not re-fire already handled alerts`() {
        val origin = GeoPoint(-1.25, 36.85)
        val path = GpsSimulator.straightEast(3.0, origin)
        val sim = GpsSimulator(path)
        val tracker = JourneyTracker(
            path.last(), AlertConfig.DEFAULT, route = null,
            initialStatus = JourneyStatus.ACTIVE, alreadyHandled = setOf(AlertLevel.EARLY, AlertLevel.PREPARE),
        )
        val samples = sim.run(speedMps = 10.0).filter { it.first > 1500.0 }
        val fired = replay(tracker, samples, sim.totalMeters)
        assertThat(fired.map { it.level }).containsExactly(AlertLevel.FINAL)
    }

    @Test
    fun `sampling becomes dense near destination and sparse far away`() {
        val dest = GeoPoint(-1.25, 36.85)
        val policy = SamplingPolicy(AlertConfig.DEFAULT)
        val far = policy.configFor(80_000.0, com.destinationalert.domain.model.EtaEstimate.UNKNOWN, 20.0)
        val near = policy.configFor(1_500.0, com.destinationalert.domain.model.EtaEstimate.UNKNOWN, 10.0)
        assertThat(far.intervalMillis).isGreaterThan(near.intervalMillis)
        assertThat(far.priority).isEqualTo(LocationPriority.BALANCED)
        assertThat(near.priority).isEqualTo(LocationPriority.HIGH_ACCURACY)
        assertThat(policy.configFor(null, com.destinationalert.domain.model.EtaEstimate.UNKNOWN, null)).isEqualTo(SamplingConfig.ACQUIRING)
        assertThat(calc.straightLineMeters(dest, dest)).isEqualTo(0.0)
    }
}
