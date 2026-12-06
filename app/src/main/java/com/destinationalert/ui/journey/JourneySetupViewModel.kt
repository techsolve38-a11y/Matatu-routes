package com.destinationalert.ui.journey

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.audio.SoundCatalog
import com.destinationalert.audio.SoundKey
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.domain.engine.DistanceCalculator
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.repository.DestinationRepository
import com.destinationalert.domain.repository.LocationProvider
import com.destinationalert.service.JourneyController
import com.destinationalert.service.StartResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class SetupState(
    val destination: Destination? = null,
    val prefs: UserPreferences = UserPreferences(),
    val soundLabels: Map<AlertLevel, String> = emptyMap(),
    val straightLineFromHereMeters: Double? = null,
    val starting: Boolean = false,
)

sealed interface SetupEvent {
    data class Started(val routeUsed: Boolean) : SetupEvent
    data object AlreadyActive : SetupEvent
}

@HiltViewModel
class JourneySetupViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val destinations: DestinationRepository,
    private val controller: JourneyController,
    private val locationProvider: LocationProvider,
    private val catalog: SoundCatalog,
) : ViewModel() {
    private val local = MutableStateFlow(SetupState())
    private val _events = MutableStateFlow<SetupEvent?>(null)
    val events: StateFlow<SetupEvent?> = _events.asStateFlow()
    private var origin: GeoPoint? = null

    private val labels = settings.preferences.map { p ->
        AlertLevel.entries.associateWith { catalog.label(SoundKey.parse(p.audioFor(it).soundKey)) }
    }

    val state: StateFlow<SetupState> = combine(local, settings.preferences, labels) { l, p, lab ->
        l.copy(prefs = p, soundLabels = lab)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SetupState())

    fun init(destination: Destination) {
        if (local.value.destination != null) return
        viewModelScope.launch {
            // Prefer the stored version (keeps its saved flag and id).
            val stored = if (destination.id != 0L) destinations.get(destination.id) else null
            local.update { it.copy(destination = stored ?: destination) }
        }
        refreshOrigin()
    }

    fun refreshOrigin() {
        viewModelScope.launch {
            val here = withTimeoutOrNull(8_000) { locationProvider.currentLocation() }?.point ?: return@launch
            origin = here
            val dest = local.value.destination ?: return@launch
            local.update { it.copy(straightLineFromHereMeters = DistanceCalculator().straightLineMeters(here, dest.point)) }
        }
    }

    fun rename(name: String) = local.update { s -> s.copy(destination = s.destination?.copy(name = name)) }
    fun setSaved(saved: Boolean) = local.update { s -> s.copy(destination = s.destination?.copy(isSaved = saved)) }

    fun setThreshold(t: AlertThreshold) {
        viewModelScope.launch { settings.setThreshold(t) }
    }

    fun setEtaAlerts(enabled: Boolean) {
        viewModelScope.launch { settings.setEtaAlertsEnabled(enabled) }
    }

    fun start(simulate: Boolean = false) {
        val dest = local.value.destination ?: return
        if (dest.name.isBlank()) return
        local.update { it.copy(starting = true) }
        viewModelScope.launch {
            val result = controller.start(dest.copy(name = dest.name.trim()), origin, simulate)
            local.update { it.copy(starting = false) }
            _events.value = when (result) {
                is StartResult.Started -> SetupEvent.Started(result.routeUsed)
                is StartResult.AlreadyActive -> SetupEvent.AlreadyActive
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }
}
