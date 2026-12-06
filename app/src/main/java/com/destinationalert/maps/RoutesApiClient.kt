package com.destinationalert.maps

import android.util.Log
import com.destinationalert.domain.engine.PolylineCodec
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.Route
import com.destinationalert.domain.repository.RouteProvider
import com.destinationalert.domain.repository.RouteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Identifies the calling app so an Android-restricted API key is accepted by Google APIs. */
data class AndroidAppIdentity(val packageName: String, val certSha1: String?)

/**
 * Google Routes API (`directions/v2:computeRoutes`) client. Used once at journey start, when
 * online, to obtain a route polyline and traffic-aware duration. The result is persisted with
 * the journey, so monitoring continues offline. Any failure falls back to straight-line mode.
 */
class RoutesApiClient(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val identity: AndroidAppIdentity,
    private val baseUrl: String = "https://routes.googleapis.com",
    private val languageCode: String = "en",
) : RouteProvider {

    override val isConfigured: Boolean get() = apiKey.isNotBlank()

    override suspend fun route(origin: GeoPoint, destination: GeoPoint): RouteResult {
        if (!isConfigured) return RouteResult.NotConfigured
        val body = json.encodeToString(
            ComputeRoutesRequest.serializer(),
            ComputeRoutesRequest(
                origin = Waypoint(Location(LatLng(origin.latitude, origin.longitude))),
                destination = Waypoint(Location(LatLng(destination.latitude, destination.longitude))),
                languageCode = languageCode,
            ),
        )
        val request = Request.Builder()
            .url("$baseUrl/directions/v2:computeRoutes")
            .header("X-Goog-Api-Key", apiKey)
            .header("X-Goog-FieldMask", "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline")
            .header("X-Android-Package", identity.packageName)
            .apply { identity.certSha1?.let { header("X-Android-Cert", it) } }
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        return withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Routes API HTTP ${response.code}")
                        return@withContext RouteResult.Failure("HTTP ${response.code}")
                    }
                    parse(text)
                }
            } catch (e: IOException) {
                Log.i(TAG, "Routes API unreachable (offline?)", e)
                RouteResult.Failure("network: ${e.message}")
            }
        }
    }

    internal fun parse(text: String): RouteResult {
        val parsed = try {
            json.decodeFromString(ComputeRoutesResponse.serializer(), text)
        } catch (e: kotlinx.serialization.SerializationException) {
            Log.w(TAG, "Unexpected Routes API response", e)
            return RouteResult.Failure("parse error")
        }
        val r = parsed.routes.firstOrNull() ?: return RouteResult.Failure("no route")
        val encoded = r.polyline?.encodedPolyline ?: return RouteResult.Failure("no polyline")
        val points = try {
            PolylineCodec.decode(encoded)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Malformed route polyline", e)
            return RouteResult.Failure("bad polyline")
        }
        if (points.size < 2) return RouteResult.Failure("route too short")
        return RouteResult.Success(
            Route(points = points, durationSeconds = parseDuration(r.duration), distanceMeters = r.distanceMeters?.toDouble()),
        )
    }

    companion object {
        private const val TAG = "RoutesApiClient"
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

        /** Routes API durations are protobuf Duration strings, e.g. "1234s" or "12.5s". */
        fun parseDuration(s: String?): Long? = s?.removeSuffix("s")?.toDoubleOrNull()?.toLong()
    }
}

/** Used when no API key is configured: journeys run in straight-line mode. */
object UnconfiguredRouteProvider : RouteProvider {
    override val isConfigured = false
    override suspend fun route(origin: GeoPoint, destination: GeoPoint) = RouteResult.NotConfigured
}

@Serializable
internal data class ComputeRoutesRequest(
    val origin: Waypoint,
    val destination: Waypoint,
    val travelMode: String = "DRIVE",
    val routingPreference: String = "TRAFFIC_AWARE",
    val languageCode: String = "en",
    val units: String = "METRIC",
)

@Serializable internal data class Waypoint(val location: Location)
@Serializable internal data class Location(val latLng: LatLng)
@Serializable internal data class LatLng(val latitude: Double, val longitude: Double)

@Serializable
internal data class ComputeRoutesResponse(val routes: List<ApiRoute> = emptyList())

@Serializable
internal data class ApiRoute(
    val distanceMeters: Int? = null,
    val duration: String? = null,
    val polyline: ApiPolyline? = null,
)

@Serializable internal data class ApiPolyline(@SerialName("encodedPolyline") val encodedPolyline: String? = null)
