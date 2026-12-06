package com.destinationalert.domain.engine

import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold
import com.destinationalert.domain.model.AlertTrigger
import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.EtaEstimate
import com.destinationalert.domain.model.FilteredLocation
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.LocationQuality
import com.destinationalert.domain.model.RemainingDistance
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AlertEngineTest {
    private val p = GeoPoint(-1.3, 36.8)
    private var t = 0L

    private fun loc(acc: Float = 10f): FilteredLocation {
        t += 3_000
        return FilteredLocation(p, p, acc, 10f, null, t, LocationQuality.GOOD)
    }

    private fun dist(m: Double) = RemainingDistance(m, DistanceKind.ROUTE)
    private val noEta = EtaEstimate.UNKNOWN

    @Test
    fun `early fires on first qualifying fix and only once`() {
        val e = AlertEngine(AlertConfig.DEFAULT)
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(2500.0), noEta)).isNull()
        val d = e.evaluate(JourneyStatus.ACTIVE, loc(), dist(1900.0), noEta)
        assertThat(d!!.level).isEqualTo(AlertLevel.EARLY)
        assertThat(d.trigger).isEqualTo(AlertTrigger.DISTANCE)
        repeat(5) { assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(1800.0 - it), noEta)).isNull() }
    }

    @Test
    fun `final alert never fires from a single reading`() {
        val e = AlertEngine(AlertConfig.DEFAULT, alreadyHandled = setOf(AlertLevel.EARLY, AlertLevel.PREPARE))
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(250.0), noEta)).isNull()
        // A drifting reading jumps back out of range: streak resets.
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(420.0), noEta)).isNull()
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(260.0), noEta)).isNull()
        val d = e.evaluate(JourneyStatus.ACTIVE, loc(), dist(240.0), noEta)
        assertThat(d!!.level).isEqualTo(AlertLevel.FINAL)
    }

    @Test
    fun `final requires at least two confirmations even if configured lower`() {
        val e = AlertEngine(AlertConfig.DEFAULT, setOf(AlertLevel.EARLY, AlertLevel.PREPARE), confirmationsFor = { 1 })
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(100.0), noEta)).isNull()
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(90.0), noEta)!!.level).isEqualTo(AlertLevel.FINAL)
    }

    @Test
    fun `most urgent qualifying level supersedes lesser levels`() {
        val e = AlertEngine(AlertConfig.DEFAULT)
        // Journey started already inside the final zone: EARLY is held back while FINAL confirms.
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(200.0), noEta)).isNull()
        val d = e.evaluate(JourneyStatus.ACTIVE, loc(), dist(190.0), noEta)
        assertThat(d!!.level).isEqualTo(AlertLevel.FINAL)
        assertThat(d.superseded).containsExactly(AlertLevel.EARLY, AlertLevel.PREPARE)
        assertThat(e.handledLevels).containsExactlyElementsIn(AlertLevel.entries)
    }

    @Test
    fun `lesser alert fires normally when no more urgent level qualifies`() {
        val e = AlertEngine(AlertConfig.DEFAULT)
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(1500.0), noEta)!!.level).isEqualTo(AlertLevel.EARLY)
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(950.0), noEta)).isNull()
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(900.0), noEta)!!.level).isEqualTo(AlertLevel.PREPARE)
    }

    @Test
    fun `inaccurate fixes neither confirm nor reset`() {
        val e = AlertEngine(AlertConfig.DEFAULT, setOf(AlertLevel.EARLY, AlertLevel.PREPARE))
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(250.0), noEta)).isNull()
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(acc = 180f), dist(900.0), noEta)).isNull()
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(230.0), noEta)!!.level).isEqualTo(AlertLevel.FINAL)
    }

    @Test
    fun `no alerts unless active`() {
        val e = AlertEngine(AlertConfig.DEFAULT)
        listOf(JourneyStatus.PAUSED, JourneyStatus.PLANNED, JourneyStatus.ARRIVED, JourneyStatus.CANCELLED).forEach { s ->
            repeat(3) { assertThat(e.evaluate(s, loc(), dist(100.0), noEta)).isNull() }
        }
    }

    @Test
    fun `trusted ETA triggers alert before distance threshold`() {
        val e = AlertEngine(AlertConfig.DEFAULT)
        val eta = EtaEstimate(seconds = 7 * 60, confidence = 0.8, speedMps = 15.0)
        val d = e.evaluate(JourneyStatus.ACTIVE, loc(), dist(6300.0), eta)
        assertThat(d!!.level).isEqualTo(AlertLevel.EARLY)
        assertThat(d.trigger).isEqualTo(AlertTrigger.ETA)
    }

    @Test
    fun `untrusted ETA is ignored`() {
        val e = AlertEngine(AlertConfig.DEFAULT)
        val eta = EtaEstimate(seconds = 60, confidence = 0.3, speedMps = 15.0)
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(6300.0), eta)).isNull()
    }

    @Test
    fun `ETA alerts can be disabled`() {
        val e = AlertEngine(AlertConfig.DEFAULT.copy(etaAlertsEnabled = false))
        val eta = EtaEstimate(seconds = 60, confidence = 0.9, speedMps = 15.0)
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(6300.0), eta)).isNull()
    }

    @Test
    fun `disabled level is skipped and not reported as superseded`() {
        val cfg = AlertConfig(
            listOf(
                AlertThreshold(AlertLevel.EARLY, 2000, null, enabled = false),
                AlertThreshold(AlertLevel.PREPARE, 1000, null),
                AlertThreshold(AlertLevel.FINAL, 300, null),
            ),
        )
        val e = AlertEngine(cfg)
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(1500.0), noEta)).isNull()
        assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(900.0), noEta)).isNull()
        val d = e.evaluate(JourneyStatus.ACTIVE, loc(), dist(880.0), noEta)
        assertThat(d!!.level).isEqualTo(AlertLevel.PREPARE)
        assertThat(d.superseded).isEmpty()
    }

    @Test
    fun `restored handled levels prevent duplicate alerts after restart`() {
        val e = AlertEngine(AlertConfig.DEFAULT, alreadyHandled = setOf(AlertLevel.EARLY))
        repeat(3) { assertThat(e.evaluate(JourneyStatus.ACTIVE, loc(), dist(1500.0), noEta)).isNull() }
    }

    @Test
    fun `geofence entry fires once and supersedes lower levels`() {
        val e = AlertEngine(AlertConfig.DEFAULT)
        val d = e.onGeofenceEntered(AlertLevel.FINAL, JourneyStatus.ACTIVE, 1_000, 280.0)
        assertThat(d!!.trigger).isEqualTo(AlertTrigger.GEOFENCE)
        assertThat(d.superseded).containsExactly(AlertLevel.EARLY, AlertLevel.PREPARE)
        assertThat(e.onGeofenceEntered(AlertLevel.FINAL, JourneyStatus.ACTIVE, 2_000, 200.0)).isNull()
    }
}
