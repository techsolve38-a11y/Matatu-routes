package com.destinationalert.ui.navigation

import kotlinx.serialization.Serializable

@Serializable data object OnboardingRoute
@Serializable data object HomeRoute
@Serializable data object SearchRoute
@Serializable data class MapPickerRoute(val initialLat: Double? = null, val initialLon: Double? = null)
@Serializable data object CoordinatesRoute

/** Destination handed to the journey configuration screen. */
@Serializable
data class JourneySetupRoute(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val address: String? = null,
    val placeId: String? = null,
    val destinationId: Long = 0,
)

@Serializable data object ActiveJourneyRoute
@Serializable data object AudioSettingsRoute
@Serializable data object SavedRoute
@Serializable data object HistoryRoute
@Serializable data object SettingsRoute
@Serializable data object DiagnosticsRoute
@Serializable data object PrivacyRoute
