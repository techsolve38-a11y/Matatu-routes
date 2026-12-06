package com.destinationalert

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.ThemeMode
import com.destinationalert.domain.repository.JourneyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class MainState(val onboardingCompleted: Boolean, val themeMode: ThemeMode, val hasActiveJourney: Boolean)

@HiltViewModel
class MainViewModel @Inject constructor(
    settings: SettingsRepository,
    journeys: JourneyRepository,
) : ViewModel() {
    val state: StateFlow<MainState?> = combine(settings.preferences, journeys.observeActive()) { p, active ->
        MainState(p.onboardingCompleted, p.themeMode, active != null)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
