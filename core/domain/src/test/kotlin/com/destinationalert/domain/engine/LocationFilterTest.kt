package com.destinationalert.domain.engine

import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationQuality
import com.destinationalert.domain.model.LocationSample
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

class LocationFilterTest {
    private val calc = DistanceCalculator()
    private val origin = GeoPoint(-1.29, 36.82)

    private fun sample(p: GeoPoint, t: Long, acc: Float? = 10f, speed: Float? = null) =
        LocationSample(p, acc, speed, null, t)

    @Test
    fun `rejects fixes with very poor accuracy`() {
        val f = LocationFilter(calc)
        assertThat(f.process(sample(origin, 1_000, acc = 500f))).isEqualTo(FilterResult.Rejected(RejectReason.INACCURATE))
    }

    @Test
    fun `rejects duplicate and out of order fixes`() {
        val f = LocationFilter(calc)
        assertThat(f.process(sample(origin, 10_000))).isInstanceOf(FilterResult.Accepted::class.java)
        assertThat(f.process(sample(origin, 10_000))).isEqualTo(FilterResult.Rejected(RejectReason.OUT_OF_ORDER))
        assertThat(f.process(sample(origin, 5_000))).isEqualTo(FilterResult.Rejected(RejectReason.OUT_OF_ORDER))
    }

    @Test
    fun `rejects a sudden 2 km jump within 3 seconds`() {
        val f = LocationFilter(calc)
        f.process(sample(origin, 0))
        val r = f.process(sample(origin.offsetMeters(0.0, 2000.0), 3_000))
        assertThat(r).isEqualTo(FilterResult.Rejected(RejectReason.IMPLAUSIBLE_JUMP))
        // Normal movement afterwards is accepted.
        assertThat(f.process(sample(origin.offsetMeters(0.0, 40.0), 6_000))).isInstanceOf(FilterResult.Accepted::class.java)
    }

    @Test
    fun `re-anchors after consecutive consistent jumps`() {
        val f = LocationFilter(calc)
        f.process(sample(origin, 0))
        val far = origin.offsetMeters(5000.0, 0.0)
        assertThat(f.process(sample(far, 3_000))).isInstanceOf(FilterResult.Rejected::class.java)
        assertThat(f.process(sample(far.offsetMeters(20.0, 0.0), 6_000))).isInstanceOf(FilterResult.Rejected::class.java)
        val third = f.process(sample(far.offsetMeters(40.0, 0.0), 9_000))
        assertThat(third).isInstanceOf(FilterResult.Accepted::class.java)
        val loc = (third as FilterResult.Accepted).location
        assertThat(calc.straightLineMeters(loc.point, far)).isLessThan(100.0)
    }

    @Test
    fun `fast but plausible highway movement is accepted`() {
        val f = LocationFilter(calc)
        f.process(sample(origin, 0, speed = 30f))
        // 30 m/s (108 km/h) for 10 s.
        assertThat(f.process(sample(origin.offsetMeters(0.0, 300.0), 10_000, speed = 30f))).isInstanceOf(FilterResult.Accepted::class.java)
    }

    @Test
    fun `smoothing damps stationary jitter`() {
        val f = LocationFilter(calc)
        val rnd = Random(7)
        var maxRaw = 0.0
        var maxSmoothed = 0.0
        for (i in 0 until 60) {
            val raw = origin.offsetMeters((rnd.nextDouble() - 0.5) * 40, (rnd.nextDouble() - 0.5) * 40)
            val r = f.process(sample(raw, i * 3_000L, acc = 15f, speed = 0f)) as FilterResult.Accepted
            if (i > 10) {
                maxRaw = maxOf(maxRaw, calc.straightLineMeters(raw, origin))
                maxSmoothed = maxOf(maxSmoothed, calc.straightLineMeters(r.location.point, origin))
            }
        }
        assertThat(maxSmoothed).isLessThan(maxRaw * 0.6)
    }

    @Test
    fun `derives speed when provider does not report it`() {
        val f = LocationFilter(calc)
        f.process(sample(origin, 0, acc = 5f))
        var last: FilterResult.Accepted? = null
        for (i in 1..10) last = f.process(sample(origin.offsetMeters(0.0, i * 30.0), i * 3_000L, acc = 5f)) as FilterResult.Accepted
        assertThat(last!!.location.speedMps.toDouble()).isWithin(3.0).of(10.0)
    }

    @Test
    fun `quality classification`() {
        assertThat(LocationFilter.qualityFor(10f)).isEqualTo(LocationQuality.GOOD)
        assertThat(LocationFilter.qualityFor(50f)).isEqualTo(LocationQuality.FAIR)
        assertThat(LocationFilter.qualityFor(150f)).isEqualTo(LocationQuality.POOR)
    }
}
