package com.destinationalert.ui.destination

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.destinationalert.R
import com.destinationalert.domain.model.Destination
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.InfoCard
import com.destinationalert.ui.components.ListRow
import com.destinationalert.ui.components.SectionHeader

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onDestination: (Destination) -> Unit,
    onPickOnMap: () -> Unit,
    onEnterCoordinates: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(selected) {
        selected?.let {
            viewModel.consumeSelection()
            onDestination(it)
        }
    }

    Scaffold(topBar = { AppTopBar(stringResource(R.string.search_title), onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).focusRequester(focus),
            )
            if (state.loading || state.resolving) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp))
            LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                item {
                    ListRow(stringResource(R.string.home_pick_on_map), stringResource(R.string.search_map_sub), Icons.Default.Map, onClick = onPickOnMap)
                    ListRow(stringResource(R.string.search_coordinates), stringResource(R.string.search_coordinates_sub), Icons.Default.EditLocationAlt, onClick = onEnterCoordinates)
                }
                when (state.problem) {
                    SearchProblem.NOT_CONFIGURED -> item {
                        InfoCard(stringResource(R.string.search_not_configured_title), stringResource(R.string.search_not_configured_body), Icons.Default.Search, Modifier.padding(vertical = 8.dp))
                    }
                    SearchProblem.OFFLINE -> item {
                        InfoCard(stringResource(R.string.search_offline_title), stringResource(R.string.search_offline_body), Icons.Default.WifiOff, Modifier.padding(vertical = 8.dp))
                    }
                    SearchProblem.FAILED -> item {
                        InfoCard(stringResource(R.string.search_failed_title), stringResource(R.string.search_failed_body), Icons.Default.WifiOff, Modifier.padding(vertical = 8.dp))
                    }
                    null -> Unit
                }
                if (state.localMatches.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.search_your_places)) }
                    items(state.localMatches, key = { "l${it.id}" }) { d ->
                        ListRow(d.name, d.address, Icons.Default.Bookmark, onClick = { onDestination(d) })
                    }
                }
                if (state.suggestions.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.search_results)) }
                    items(state.suggestions, key = { it.placeId }) { s ->
                        ListRow(s.primary, s.secondary, Icons.Default.Place, iconTint = MaterialTheme.colorScheme.primary, onClick = { viewModel.select(s) })
                    }
                }
            }
        }
    }
}
