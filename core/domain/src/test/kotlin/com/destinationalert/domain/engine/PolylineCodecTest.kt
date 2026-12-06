package com.destinationalert.domain.engine

import com.destinationalert.domain.model.GeoPoint
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PolylineCodecTest {

    // Reference example from Google's polyline algorithm documentation.
    private val reference = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"
    private val referencePoints = listOf(GeoPoint(38.5, -120.2), GeoPoint(40.7, -120.95), GeoPoint(43.252, -126.453))

    @Test
    fun `decodes documented reference polyline`() {
        val pts = PolylineCodec.decode(reference)
        assertThat(pts).hasSize(3)
        pts.zip(referencePoints).forEach { (a, b) ->
            assertThat(a.latitude).isWithin(1e-5).of(b.latitude)
            assertThat(a.longitude).isWithin(1e-5).of(b.longitude)
        }
    }

    @Test
    fun `encodes documented reference points`() {
        assertThat(PolylineCodec.encode(referencePoints)).isEqualTo(reference)
    }

    @Test
    fun `round trips southern and eastern hemisphere coordinates`() {
        val pts = GpsSimulator.NAIROBI_CBD_TO_WESTLANDS
        val decoded = PolylineCodec.decode(PolylineCodec.encode(pts))
        decoded.zip(pts).forEach { (a, b) ->
            assertThat(a.latitude).isWithin(1e-5).of(b.latitude)
            assertThat(a.longitude).isWithin(1e-5).of(b.longitude)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `malformed input is rejected`() {
        PolylineCodec.decode("_p~iF~ps|U_")
    }
}
