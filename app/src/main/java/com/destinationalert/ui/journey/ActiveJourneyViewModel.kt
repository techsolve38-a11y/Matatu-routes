package com.destinationalert.ui.journey

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.audio.ActiveAlert
import com.destinationalert.audio.AlertDispatcher
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.domain.model.Journey
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.service.JourneyController
import com.destinationalert.service.JourneyMonitor
import com.destinationalert.service.LiveJourneyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ActiveJourneyState(
    val loaded: Boolean = false,
    val journey: Journey? = null,
    val live: LiveJourneyState? = null,
    val alert: ActiveAlert? = null,
    val prefs: UserPreferences = UserPreferences(),
)

@HiltViewModel
class ActiveJourneyViewModel @Inject constructor(
    journeys: JourneyRepository,
    monitor: JourneyMonitor,
    dispatcher: AlertDispatcher,
    settings: SettingsRepository,
    private val controller: JourneyController,
) : ViewModel() {
    val state: StateFlow<ActiveJourneyState> = combine(journeys.observeActive(), monitor.state, dispatcher.active, settings.preferences) { j, live, alert, prefs ->
        ActiveJourneyState(true, j, live?.takeIf { it.journeyId == j?.id }, alert, prefs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveJourneyState())

    private fun withJourney(block: suspend (Long) -> Unit) {
        val id = state.value.journey?.id ?: return
        viewModelScope.launch { block(id) }
    }

    fun pause() = withJourney { controller.pause(it) }
    fun resume() = withJourney { id -> controller.resume(id); controller.startService(id) }
    fun cancel() = withJourney { controller.cancel(it) }
    fun complete() = withJourney { controller.complete(it) }
    fun stopAlarm() = withJourney { controller.acknowledgeAlert(it) }

    /** Re-attach the service if the user reopens the app after monitoring was stopped by the system. */
    fun ensureServiceRunning() = withJourney { id ->
        if (state.value.live == null && state.value.journey?.status?.isMonitoring == true) controller.startService(id)
    }
}
