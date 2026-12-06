package com.destinationalert.maps

import android.content.Context
import android.util.Log
import com.destinationalert.BuildConfig
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.CircularBounds
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

data class PlaceSuggestion(val placeId: String, val primary: String, val secondary: String?)

sealed interface PlaceSearchResult {
    data class Suggestions(val items: List<PlaceSuggestion>) : PlaceSearchResult
    data class Error(val offline: Boolean) : PlaceSearchResult
    data object NotConfigured : PlaceSearchResult
}

interface PlaceSearch {
    val isConfigured: Boolean
    suspend fun autocomplete(query: String, near: GeoPoint?): PlaceSearchResult
    suspend fun details(suggestion: PlaceSuggestion): Destination?
}

/**
 * Google Places (New) autocomplete, restricted to Kenya by default ([countries] is configurable
 * for international expansion). Uses session tokens so a search + selection is billed as one session.
 */
@Singleton
class GooglePlaceSearch @Inject constructor(
    @ApplicationContext private val context: Context,
) : PlaceSearch {
    var countries: List<String> = listOf("KE")

    override val isConfigured: Boolean get() = BuildConfig.MAPS_API_KEY.isNotBlank()

    private val client: PlacesClient? by lazy {
        if (!isConfigured) null else {
            if (!Places.isInitialized()) Places.initializeWithNewPlacesApiEnabled(context, BuildConfig.MAPS_API_KEY)
            Places.createClient(context)
        }
    }
    private var token: AutocompleteSessionToken? = null

    override suspend fun autocomplete(query: String, near: GeoPoint?): PlaceSearchResult {
        val c = client ?: return PlaceSearchResult.NotConfigured
        val sessionToken = token ?: AutocompleteSessionToken.newInstance().also { token = it }
        val request = FindAutocompletePredictionsRequest.builder()
            .setQuery(query)
            .setCountries(countries)
            .setSessionToken(sessionToken)
            .apply { near?.let { setLocationBias(CircularBounds.newInstance(LatLng(it.latitude, it.longitude), 30_000.0)) } }
            .build()
        return try {
            val response = c.findAutocompletePredictions(request).await()
            PlaceSearchResult.Suggestions(
                response.autocompletePredictions.map {
                    PlaceSuggestion(it.placeId, it.getPrimaryText(null).toString(), it.getSecondaryText(null).toString().ifBlank { null })
                },
            )
        } catch (e: ApiException) {
            Log.w(TAG, "Autocomplete failed: ${e.statusCode}", e)
            PlaceSearchResult.Error(offline = e.statusCode == com.google.android.gms.common.api.CommonStatusCodes.NETWORK_ERROR)
        }
    }

    override suspend fun details(suggestion: PlaceSuggestion): Destination? {
        val c = client ?: return null
        val request = FetchPlaceRequest.builder(suggestion.placeId, listOf(Place.Field.ID, Place.Field.DISPLAY_NAME, Place.Field.FORMATTED_ADDRESS, Place.Field.LOCATION))
            .setSessionToken(token)
            .build()
        return try {
            val place = c.fetchPlace(request).await().place
            token = null // session ends with the details request
            val loc = place.location ?: return null
            Destination(
                name = place.displayName ?: suggestion.primary,
                point = GeoPoint(loc.latitude, loc.longitude),
                address = place.formattedAddress ?: suggestion.secondary,
                placeId = place.id,
            )
        } catch (e: ApiException) {
            Log.w(TAG, "Place details failed: ${e.statusCode}", e)
            null
        }
    }

    private companion object {
        const val TAG = "GooglePlaceSearch"
    }
}
