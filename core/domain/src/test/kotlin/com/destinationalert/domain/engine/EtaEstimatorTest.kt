package com.destinationalert.domain.engine

import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.LocationQuality
import com.destinationalert.domain.model.RemainingDistance
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EtaEstimatorTest {

    private fun route(m: Double) = RemainingDistance(m, DistanceKind.ROUTE)

    @Test
    fun `no estimate without observations or prior`() {
        val e = EtaEstimator()
        val r = e.update(0, route(5000.0), 10.0, LocationQuality.GOOD)
        assertThat(r.seconds).isNull()
        assertThat(r.isTrusted).isFalse()
    }

    @Test
    fun `prior-only estimate is shown but never trusted`() {
        val e = EtaEstimator(priorSpeedMps = 10.0)
        val r = e.update(0, route(6000.0), 0.0, LocationQuality.GOOD)
        assertThat(r.seconds).isEqualTo(600)
        assertThat(r.isTrusted).isFalse()
    }

    @Test
    fun `steady progress produces a trusted accurate ETA`() {
        val e = EtaEstimator()
        var remaining = 10_000.0
        var last = e.update(0, route(remaining), 10.0, LocationQuality.GOOD)
        for (i in 1..80) { // 4 minutes at 3 s intervals, 10 m/s
            remaining -= 30.0
            last = e.update(i * 3_000L, route(remaining), 10.0, LocationQuality.GOOD)
        }
        assertThat(last.isTrusted).isTrue()
        assertThat(last.seconds!!.toDouble()).isWithin(10.0).of(remaining / 10.0)
    }

    @Test
    fun `stationary vehicle yields no ETA`() {
        val e = EtaEstimator(priorSpeedMps = 10.0)
        var last = e.update(0, route(3000.0), 0.0, LocationQuality.GOOD)
        for (i in 1..120) last = e.update(i * 3_000L, route(3000.0), 0.0, LocationQuality.GOOD)
        assertThat(last.seconds).isNull()
        assertThat(last.confidence).isEqualTo(0.0)
    }

    @Test
    fun `traffic slowdown increases ETA`() {
        val e = EtaEstimator()
        var remaining = 8_000.0
        var t = 0L
        repeat(100) { remaining -= 36.0; t += 3_000; e.update(t, route(remaining), 12.0, LocationQuality.GOOD) }
        val fast = e.update(t + 3_000, route(remaining - 36), 12.0, LocationQuality.GOOD)
        remaining -= 36
        t += 3_000
        var slow = fast
        repeat(100) { remaining -= 3.0; t += 3_000; slow = e.update(t, route(remaining), 1.0, LocationQuality.GOOD) }
        assertThat(slow.seconds!!).isGreaterThan(fast.seconds!!)
    }

    @Test
    fun `straight line and poor accuracy reduce confidence`() {
        fun run(kind: DistanceKind, q: LocationQuality): Double {
            val e = EtaEstimator()
            var remaining = 10_000.0
            var last = e.update(0, RemainingDistance(remaining, kind), 10.0, q)
            for (i in 1..80) { remaining -= 30; last = e.update(i * 3_000L, RemainingDistance(remaining, kind), 10.0, q) }
            return last.confidence
        }
        val best = run(DistanceKind.ROUTE, LocationQuality.GOOD)
        assertThat(run(DistanceKind.STRAIGHT_LINE, LocationQuality.GOOD)).isLessThan(best)
        assertThat(run(DistanceKind.ROUTE, LocationQuality.POOR)).isLessThan(EtaEstimateTrusted)
    }

    @Test
    fun `switching distance kind resets observation history`() {
        val e = EtaEstimator()
        var remaining = 10_000.0
        for (i in 0..80) { remaining -= 30; e.update(i * 3_000L, route(remaining), 10.0, LocationQuality.GOOD) }
        val afterSwitch = e.update(81 * 3_000L, RemainingDistance(remaining * 0.8, DistanceKind.STRAIGHT_LINE), 10.0, LocationQuality.GOOD)
        assertThat(afterSwitch.isTrusted).isFalse()
    }

    private val EtaEstimateTrusted = com.destinationalert.domain.model.EtaEstimate.TRUSTED_CONFIDENCE
}
