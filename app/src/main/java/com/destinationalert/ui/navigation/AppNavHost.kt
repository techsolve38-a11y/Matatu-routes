package com.destinationalert.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.ui.audio.AudioSettingsScreen
import com.destinationalert.ui.destination.CoordinatesScreen
import com.destinationalert.ui.destination.MapPickerScreen
import com.destinationalert.ui.destination.SearchScreen
import com.destinationalert.ui.history.HistoryScreen
import com.destinationalert.ui.home.HomeScreen
import com.destinationalert.ui.journey.ActiveJourneyScreen
import com.destinationalert.ui.journey.JourneySetupScreen
import com.destinationalert.ui.onboarding.OnboardingScreen
import com.destinationalert.ui.saved.SavedScreen
import com.destinationalert.ui.settings.DiagnosticsScreen
import com.destinationalert.ui.settings.PrivacyScreen
import com.destinationalert.ui.settings.SettingsScreen

private fun Destination.toSetupRoute() = JourneySetupRoute(name, point.latitude, point.longitude, address, placeId, id)

private fun NavHostController.openSetup(d: Destination) = navigate(d.toSetupRoute())

@Composable
fun AppNavHost(startOnboarding: Boolean, hasActiveJourney: Boolean) {
    val nav = rememberNavController()
    val start: Any = when {
        startOnboarding -> OnboardingRoute
        hasActiveJourney -> ActiveJourneyRoute
        else -> HomeRoute
    }
    NavHost(navController = nav, startDestination = start) {
        composable<OnboardingRoute> {
            OnboardingScreen(onDone = { nav.navigate(HomeRoute) { popUpTo<OnboardingRoute> { inclusive = true } } })
        }
        composable<HomeRoute> {
            HomeScreen(
                onSearch = { nav.navigate(SearchRoute) },
                onPickOnMap = { nav.navigate(MapPickerRoute()) },
                onDestination = { nav.openSetup(it) },
                onOpenActiveJourney = { nav.navigate(ActiveJourneyRoute) },
                onSaved = { nav.navigate(SavedRoute) },
                onHistory = { nav.navigate(HistoryRoute) },
                onSettings = { nav.navigate(SettingsRoute) },
            )
        }
        composable<SearchRoute> {
            SearchScreen(
                onBack = { nav.popBackStack() },
                onDestination = { nav.openSetup(it) },
                onPickOnMap = { nav.navigate(MapPickerRoute()) },
                onEnterCoordinates = { nav.navigate(CoordinatesRoute) },
            )
        }
        composable<MapPickerRoute> { entry ->
            val r = entry.toRoute<MapPickerRoute>()
            MapPickerScreen(
                initial = if (r.initialLat != null && r.initialLon != null) GeoPoint(r.initialLat, r.initialLon) else null,
                onBack = { nav.popBackStack() },
                onPicked = { nav.openSetup(it) },
                onEnterCoordinates = { nav.navigate(CoordinatesRoute) },
            )
        }
        composable<CoordinatesRoute> {
            CoordinatesScreen(onBack = { nav.popBackStack() }, onPicked = { nav.openSetup(it) })
        }
        composable<JourneySetupRoute> { entry ->
            val r = entry.toRoute<JourneySetupRoute>()
            JourneySetupScreen(
                destination = Destination(id = r.destinationId, name = r.name, point = GeoPoint(r.latitude, r.longitude), address = r.address, placeId = r.placeId),
                onBack = { nav.popBackStack() },
                onAudioSettings = { nav.navigate(AudioSettingsRoute) },
                onStarted = { nav.navigate(ActiveJourneyRoute) { popUpTo<HomeRoute>(); launchSingleTop = true } },
            )
        }
        composable<ActiveJourneyRoute> {
            ActiveJourneyScreen(
                onBack = { if (!nav.popBackStack()) nav.navigate(HomeRoute) },
                // Journey completed or cancelled: return to a fresh Home (the trip is now in History).
                onFinished = { nav.navigate(HomeRoute) { popUpTo(0); launchSingleTop = true } },
            )
        }
        composable<AudioSettingsRoute> { AudioSettingsScreen(onBack = { nav.popBackStack() }) }
        composable<SavedRoute> { SavedScreen(onBack = { nav.popBackStack() }, onDestination = { nav.openSetup(it) }) }
        composable<HistoryRoute> { HistoryScreen(onBack = { if (!nav.popBackStack()) nav.navigate(HomeRoute) }) }
        composable<SettingsRoute> {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onAudio = { nav.navigate(AudioSettingsRoute) },
                onDiagnostics = { nav.navigate(DiagnosticsRoute) },
                onPrivacy = { nav.navigate(PrivacyRoute) },
            )
        }
        composable<DiagnosticsRoute> { DiagnosticsScreen(onBack = { nav.popBackStack() }) }
        composable<PrivacyRoute> {
            PrivacyScreen(onBack = { nav.popBackStack() }, onDataDeleted = { nav.navigate(HomeRoute) { popUpTo(0) } })
        }
    }
}
