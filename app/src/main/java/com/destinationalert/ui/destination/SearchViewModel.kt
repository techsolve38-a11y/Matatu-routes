package com.destinationalert.ui.destination

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.domain.model.Destination
import com.destinationalert.domain.model.GeoPoint
import com.destinationalert.domain.repository.DestinationRepository
import com.destinationalert.domain.repository.LocationProvider
import com.destinationalert.maps.PlaceSearch
import com.destinationalert.maps.PlaceSearchResult
import com.destinationalert.maps.PlaceSuggestion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SearchProblem { NOT_CONFIGURED, OFFLINE, FAILED }

data class SearchState(
    val query: String = "",
    val suggestions: List<PlaceSuggestion> = emptyList(),
    val localMatches: List<Destination> = emptyList(),
    val loading: Boolean = false,
    val problem: SearchProblem? = null,
    val resolving: Boolean = false,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val placeSearch: PlaceSearch,
    private val locationProvider: LocationProvider,
    destinations: DestinationRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val remote = MutableStateFlow(SearchState(problem = if (placeSearch.isConfigured) null else SearchProblem.NOT_CONFIGURED))
    private var bias: GeoPoint? = null

    private val _selected = MutableStateFlow<Destination?>(null)
    val selected: StateFlow<Destination?> = _selected.asStateFlow()

    val state: StateFlow<SearchState> = combine(query, remote, destinations.observeSaved(), destinations.observeRecent(20)) { q, r, saved, recent ->
        val local = if (q.isBlank()) emptyList() else (saved + recent).distinctBy { it.id }
            .filter { it.name.contains(q, ignoreCase = true) || it.address?.contains(q, ignoreCase = true) == true }
        r.copy(query = q, localMatches = local)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchState())

    init {
        viewModelScope.launch { bias = locationProvider.currentLocation()?.point }
        viewModelScope.launch {
            query.debounce(350).distinctUntilChanged().collect { q -> search(q) }
        }
    }

    fun onQueryChange(q: String) {
        query.value = q
    }

    private suspend fun search(q: String) {
        if (!placeSearch.isConfigured) return
        if (q.trim().length < 2) {
            remote.update { it.copy(suggestions = emptyList(), loading = false, problem = null) }
            return
        }
        remote.update { it.copy(loading = true) }
        when (val r = placeSearch.autocomplete(q.trim(), bias)) {
            is PlaceSearchResult.Suggestions -> remote.update { it.copy(suggestions = r.items, loading = false, problem = null) }
            is PlaceSearchResult.Error -> remote.update { it.copy(loading = false, problem = if (r.offline) SearchProblem.OFFLINE else SearchProblem.FAILED) }
            PlaceSearchResult.NotConfigured -> remote.update { it.copy(loading = false, problem = SearchProblem.NOT_CONFIGURED) }
        }
    }

    fun select(suggestion: PlaceSuggestion) {
        viewModelScope.launch {
            remote.update { it.copy(resolving = true) }
            val d = placeSearch.details(suggestion)
            remote.update { it.copy(resolving = false, problem = if (d == null) SearchProblem.FAILED else it.problem) }
            _selected.value = d
        }
    }

    fun consumeSelection() {
        _selected.value = null
    }
}
