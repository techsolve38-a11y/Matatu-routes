package com.destinationalert.domain.engine

import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.FilteredLocation
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationQuality
import com.destinationalert.domain.model.Route
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RouteMatcherTest {
    private val calc = DistanceCalculator()
    private val o = GeoPoint(-1.3, 36.8)

    // L-shaped route: 2 km east, then 1 km north.
    private val corner = o.offsetMeters(0.0, 2000.0)
    private val end = corner.offsetMeters(1000.0, 0.0)
    private val route = Route(listOf(o, corner, end), durationSeconds = 300, distanceMeters = 3000.0)

    private fun loc(p: GeoPoint, t: Long = 0, acc: Float = 10f) =
        FilteredLocation(p, p, acc, 10f, null, t, LocationQuality.GOOD)

    @Test
    fun `remaining route distance follows the polyline not the straight line`() {
        val m = RouteMatcher(route, end, calc)
        val match = m.match(loc(o.offsetMeters(5.0, 500.0)))
        assertThat(match.onRoute).isTrue()
        assertThat(match.remainingRouteMeters).isWithin(5.0).of(2500.0)
        // Straight-line would be ~1.8 km; route distance must be larger.
        val r = calc.remaining(o.offsetMeters(5.0, 500.0), end, match)
        assertThat(r.kind).isEqualTo(DistanceKind.ROUTE)
        assertThat(r.meters).isGreaterThan(calc.straightLineMeters(o.offsetMeters(5.0, 500.0), end) + 500)
    }

    @Test
    fun `projection reports distance from route`() {
        val m = RouteMatcher(route, end, calc)
        val match = m.match(loc(o.offsetMeters(40.0, 1000.0)))
        assertThat(match.distanceFromRouteMeters).isWithin(1.0).of(40.0)
        assertThat(match.distanceAlongRouteMeters).isWithin(2.0).of(1000.0)
    }

    @Test
    fun `deviation requires consecutive off-route fixes and rejoin is detected`() {
        val m = RouteMatcher(route, end, calc)
        assertThat(m.match(loc(o.offsetMeters(0.0, 200.0), 0)).onRoute).isTrue()
        // 400 m south of the road: off-route.
        val first = m.match(loc(o.offsetMeters(-400.0, 400.0), 3_000))
        assertThat(first.deviated).isFalse()
        m.match(loc(o.offsetMeters(-400.0, 450.0), 6_000))
        val third = m.match(loc(o.offsetMeters(-400.0, 500.0), 9_000))
        assertThat(third.deviated).isTrue()
        assertThat(third.onRoute).isFalse()
        val r = calc.remaining(o.offsetMeters(-400.0, 500.0), end, third)
        assertThat(r.kind).isEqualTo(DistanceKind.STRAIGHT_LINE)
        // Back on the road.
        m.match(loc(o.offsetMeters(0.0, 800.0), 12_000))
        val rejoined = m.match(loc(o.offsetMeters(0.0, 850.0), 15_000))
        assertThat(rejoined.deviated).isFalse()
        assertThat(rejoined.onRoute).isTrue()
    }

    @Test
    fun `tolerance widens with poor accuracy`() {
        val m = RouteMatcher(route, end, calc)
        repeat(4) { i -> m.match(loc(o.offsetMeters(100.0, 300.0 + i * 30), i * 3_000L, acc = 90f)) }
        assertThat(m.match(loc(o.offsetMeters(100.0, 450.0), 15_000, acc = 90f)).deviated).isFalse()
    }

    @Test
    fun `does not snap backwards onto an earlier parallel segment`() {
        // Out-and-back route: east 1 km, north 30 m, then west 1 km.
        val a = o
        val b = o.offsetMeters(0.0, 1000.0)
        val c = b.offsetMeters(30.0, 0.0)
        val d = a.offsetMeters(30.0, 0.0)
        val m = RouteMatcher(Route(listOf(a, b, c, d), null, null), d, calc)
        // Progress along the outbound leg up to the turn.
        for (i in 0..10) m.match(loc(o.offsetMeters(0.0, i * 100.0), i * 3_000L))
        m.match(loc(c, 36_000))
        // Now on the return leg, roughly equidistant from both legs.
        val match = m.match(loc(b.offsetMeters(20.0, -300.0), 39_000))
        assertThat(match.distanceAlongRouteMeters).isGreaterThan(1000.0)
    }
}
