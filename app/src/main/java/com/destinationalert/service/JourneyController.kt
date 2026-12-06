package com.destinationalert.service

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import com.destinationalert.audio.AlertDispatcher
import com.destinationalert.data.repository.Clock
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.domain.engine.JourneyEvent
import com.destinationalert.domain.engine.JourneyStateMachine
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.engine.TransitionResult
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.model.Journey
import com.destinationalert.domain.model.Route
import com.destinationalert.domain.repository.DestinationRepository
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.domain.repository.RouteProvider
import com.destinationalert.domain.repository.RouteResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

sealed interface StartResult {
    data class Started(val journeyId: Long, val routeUsed: Boolean) : StartResult
    data class AlreadyActive(val journeyId: Long) : StartResult
}

/**
 * The single writer of journey state. Every status change is validated by
 * [JourneyStateMachine] and persisted before the foreground service reacts to it, so the UI,
 * notification actions and the service can never disagree about the journey's state.
 */
@Singleton
class JourneyController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val journeys: JourneyRepository,
    private val destinations: DestinationRepository,
    private val settings: SettingsRepository,
    private val routeProvider: RouteProvider,
    private val dispatcher: AlertDispatcher,
    private val notifications: JourneyNotifications,
    private val clock: Clock,
) {
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /**
     * Creates and starts a journey. If online and enabled, a route is fetched first (bounded to a
     * few seconds) and stored with the journey; without it the journey runs on straight-line
     * distance, which is the offline baseline.
     */
    suspend fun start(destination: Destination, origin: GeoPoint?, simulate: Boolean = false): StartResult {
        journeys.getActive()?.let { return StartResult.AlreadyActive(it.id) }
        val prefs = settings.current()
        val now = clock.now()
        val destinationId = destinations.upsert(destination.copy(lastUsedAtMillis = now))

        var route: Route? = null
        if (prefs.useOnlineRoutes && origin != null && routeProvider.isConfigured) {
            when (val r = withTimeoutOrNull(ROUTE_TIMEOUT_MILLIS) { routeProvider.route(origin, destination.point) }) {
                is RouteResult.Success -> route = r.route
                is RouteResult.Failure -> Log.i(TAG, "Route unavailable, using straight-line monitoring: ${r.reason}")
                RouteResult.NotConfigured, null -> Log.i(TAG, "Route not fetched (not configured or timed out)")
            }
        }

        val journeyId = journeys.create(
            Journey(
                destination = destination.copy(id = destinationId),
                status = JourneyStatus.ACTIVE,
                alertConfig = prefs.alertConfig,
                route = route,
                createdAtMillis = now,
                startedAtMillis = now,
            ),
        )
        startService(journeyId, simulate)
        return StartResult.Started(journeyId, routeUsed = route != null)
    }

    fun startService(journeyId: Long, simulate: Boolean = false) {
        ContextCompat.startForegroundService(context, JourneyService.startIntent(context, journeyId, simulate))
    }

    suspend fun pause(journeyId: Long) = transition(journeyId, JourneyEvent.PAUSE)
    suspend fun resume(journeyId: Long) = transition(journeyId, JourneyEvent.RESUME)

    suspend fun cancel(journeyId: Long): Boolean {
        dispatcher.stop()
        notifications.cancelAlert()
        return transition(journeyId, JourneyEvent.CANCEL)
    }

    suspend fun complete(journeyId: Long): Boolean {
        dispatcher.stop()
        notifications.cancelAlert()
        journeys.acknowledgeAlerts(journeyId, clock.now())
        return transition(journeyId, JourneyEvent.COMPLETE)
    }

    /** Called by the service when the final alert fires. */
    suspend fun markArrived(journeyId: Long) = transition(journeyId, JourneyEvent.ARRIVAL_DETECTED)

    suspend fun acknowledgeAlert(journeyId: Long) {
        dispatcher.stop()
        notifications.cancelAlert()
        journeys.acknowledgeAlerts(journeyId, clock.now())
    }

    private suspend fun transition(journeyId: Long, event: JourneyEvent): Boolean {
        val journey = journeys.get(journeyId) ?: return false
        return when (val result = JourneyStateMachine.transition(journey.status, event)) {
            is TransitionResult.Moved -> {
                journeys.updateStatus(journeyId, result.to, clock.now())
                true
            }
            is TransitionResult.Invalid -> {
                Log.w(TAG, "Ignored $event for journey $journeyId in state ${journey.status}")
                false
            }
        }
    }

    private companion object {
        const val TAG = "JourneyController"
        const val ROUTE_TIMEOUT_MILLIS = 6_000L
    }
}
