package com.destinationalert.service

import com.destinationalert.domain.engine.JourneyProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class LiveJourneyState(
    val journeyId: Long,
    val progress: JourneyProgress,
    val simulated: Boolean,
    val routeAvailable: Boolean,
)

/** In-memory bridge from the foreground service to the UI (persisted state lives in Room). */
@Singleton
class JourneyMonitor @Inject constructor() {
    private val _state = MutableStateFlow<LiveJourneyState?>(null)
    val state: StateFlow<LiveJourneyState?> = _state.asStateFlow()

    internal fun publish(state: LiveJourneyState?) {
        _state.value = state
    }
}
