package com.destinationalert.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.Journey
import com.destinationalert.domain.repository.DestinationRepository
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.service.JourneyMonitor
import com.destinationalert.service.LiveJourneyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeState(
    val activeJourney: Journey? = null,
    val live: LiveJourneyState? = null,
    val recent: List<Destination> = emptyList(),
    val saved: List<Destination> = emptyList(),
    val prefs: UserPreferences = UserPreferences(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    journeys: JourneyRepository,
    destinations: DestinationRepository,
    monitor: JourneyMonitor,
    settings: SettingsRepository,
) : ViewModel() {
    val state: StateFlow<HomeState> = combine(
        journeys.observeActive(),
        monitor.state,
        destinations.observeRecent(6),
        destinations.observeSaved(),
        settings.preferences,
    ) { active, live, recent, saved, prefs ->
        HomeState(active, live?.takeIf { it.journeyId == active?.id }, recent, saved, prefs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())
}
