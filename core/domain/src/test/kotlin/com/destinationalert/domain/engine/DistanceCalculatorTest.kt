package com.destinationalert.domain.engine

import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.GeoPoint
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DistanceCalculatorTest {
    private val calc = DistanceCalculator()

    @Test
    fun `zero distance for identical points`() {
        val p = GeoPoint(-1.2921, 36.8219)
        assertThat(calc.straightLineMeters(p, p)).isWithin(1e-6).of(0.0)
    }

    @Test
    fun `nairobi to mombasa straight line is about 440 km`() {
        val nairobi = GeoPoint(-1.2921, 36.8219)
        val mombasa = GeoPoint(-4.0435, 39.6682)
        assertThat(calc.straightLineMeters(nairobi, mombasa)).isWithin(500.0).of(439_924.0)
    }

    @Test
    fun `one degree of latitude is about 111 km`() {
        assertThat(calc.straightLineMeters(GeoPoint(0.0, 37.0), GeoPoint(1.0, 37.0))).isWithin(100.0).of(111_195.0)
    }

    @Test
    fun `distance is symmetric`() {
        val a = GeoPoint(-1.28, 36.82)
        val b = GeoPoint(-1.17, 36.93)
        assertThat(calc.straightLineMeters(a, b)).isWithin(1e-6).of(calc.straightLineMeters(b, a))
    }

    @Test
    fun `bearings for cardinal directions`() {
        val o = GeoPoint(-1.3, 36.8)
        assertThat(calc.bearingDegrees(o, o.offsetMeters(1000.0, 0.0))).isWithin(0.5).of(0.0)
        assertThat(calc.bearingDegrees(o, o.offsetMeters(0.0, 1000.0))).isWithin(0.5).of(90.0)
        assertThat(calc.bearingDegrees(o, o.offsetMeters(-1000.0, 0.0))).isWithin(0.5).of(180.0)
        assertThat(calc.bearingDegrees(o, o.offsetMeters(0.0, -1000.0))).isWithin(0.5).of(270.0)
    }

    @Test
    fun `offset helper moves by requested metres`() {
        val o = GeoPoint(-1.3, 36.8)
        assertThat(calc.straightLineMeters(o, o.offsetMeters(300.0, 400.0))).isWithin(1.0).of(500.0)
    }

    @Test
    fun `remaining distance without route is labelled straight line`() {
        val a = GeoPoint(-1.3, 36.8)
        val r = calc.remaining(a, a.offsetMeters(0.0, 2000.0), routeMatch = null)
        assertThat(r.kind).isEqualTo(DistanceKind.STRAIGHT_LINE)
        assertThat(r.meters).isWithin(2.0).of(2000.0)
    }

    @Test
    fun `polyline length sums segments`() {
        val o = GeoPoint(-1.3, 36.8)
        val pts = listOf(o, o.offsetMeters(0.0, 1000.0), o.offsetMeters(1000.0, 1000.0))
        assertThat(calc.polylineLengthMeters(pts)).isWithin(2.0).of(2000.0)
    }
}
