package com.destinationalert.maps

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.destinationalert.domain.engine.PolylineCodec
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.repository.RouteResult
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class RoutesApiClientTest {
    private val server = MockWebServer()
    private val http = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build()
    private val identity = AndroidAppIdentity("com.destinationalert.app", "AB12")
    private val origin = GeoPoint(-1.2864, 36.825)
    private val dest = GeoPoint(-1.2676, 36.8108)

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun client(key: String = "test-key") = RoutesApiClient(http, key, identity, baseUrl = server.url("/").toString().trimEnd('/'))

    @Test
    fun parsesRouteAndSendsRequiredHeaders() = runTest {
        val poly = PolylineCodec.encode(listOf(origin, GeoPoint(-1.28, 36.817), dest))
        server.enqueue(MockResponse().setBody("""{"routes":[{"distanceMeters":3210,"duration":"642s","polyline":{"encodedPolyline":"$poly"}}]}"""))
        val result = client().route(origin, dest)
        assertThat(result).isInstanceOf(RouteResult.Success::class.java)
        val route = (result as RouteResult.Success).route
        assertThat(route.points).hasSize(3)
        assertThat(route.durationSeconds).isEqualTo(642)
        assertThat(route.distanceMeters).isEqualTo(3210.0)

        val req = server.takeRequest()
        assertThat(req.path).isEqualTo("/directions/v2:computeRoutes")
        assertThat(req.getHeader("X-Goog-Api-Key")).isEqualTo("test-key")
        assertThat(req.getHeader("X-Goog-FieldMask")).contains("routes.polyline.encodedPolyline")
        assertThat(req.getHeader("X-Android-Package")).isEqualTo("com.destinationalert.app")
        assertThat(req.getHeader("X-Android-Cert")).isEqualTo("AB12")
        val body = req.body.readUtf8()
        assertThat(body).contains("\"travelMode\":\"DRIVE\"")
        assertThat(body).contains("-1.2864")
    }

    @Test
    fun httpErrorBecomesFailure() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"status":"PERMISSION_DENIED"}}"""))
        assertThat(client().route(origin, dest)).isEqualTo(RouteResult.Failure("HTTP 403"))
    }

    @Test
    fun emptyOrMalformedResponsesBecomeFailures() = runTest {
        server.enqueue(MockResponse().setBody("{}"))
        assertThat(client().route(origin, dest)).isInstanceOf(RouteResult.Failure::class.java)
        server.enqueue(MockResponse().setBody("not json"))
        assertThat(client().route(origin, dest)).isInstanceOf(RouteResult.Failure::class.java)
        server.enqueue(MockResponse().setBody("""{"routes":[{"polyline":{"encodedPolyline":"_p~iF~ps|U_"}}]}"""))
        assertThat(client().route(origin, dest)).isEqualTo(RouteResult.Failure("bad polyline"))
    }

    @Test
    fun networkFailureBecomesFailureNotException() = runTest {
        server.shutdown()
        assertThat(client().route(origin, dest)).isInstanceOf(RouteResult.Failure::class.java)
    }

    @Test
    fun blankKeyIsNotConfigured() = runTest {
        val c = client(key = "")
        assertThat(c.isConfigured).isFalse()
        assertThat(c.route(origin, dest)).isEqualTo(RouteResult.NotConfigured)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun durationParsing() {
        assertThat(RoutesApiClient.parseDuration("1234s")).isEqualTo(1234)
        assertThat(RoutesApiClient.parseDuration("12.7s")).isEqualTo(12)
        assertThat(RoutesApiClient.parseDuration(null)).isNull()
        assertThat(RoutesApiClient.parseDuration("abc")).isNull()
    }
}
