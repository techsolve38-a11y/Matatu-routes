package com.destinationalert.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.destinationalert.R
import com.destinationalert.domain.model.Destination
import com.destinationalert.ui.components.EmptyState
import com.destinationalert.ui.components.ListRow
import com.destinationalert.ui.components.SectionHeader
import com.destinationalert.util.Formatters

@Composable
fun HomeScreen(
    onSearch: () -> Unit,
    onPickOnMap: () -> Unit,
    onDestination: (Destination) -> Unit,
    onOpenActiveJourney: () -> Unit,
    onSaved: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_greeting), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_title)) }
                }
                Spacer(Modifier.padding(8.dp))
            }

            state.activeJourney?.let { journey ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenActiveJourney),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.home_active_journey), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                                Text(journey.destination.name, style = MaterialTheme.typography.titleLarge)
                                val remaining = state.live?.progress?.remaining?.meters ?: journey.lastRemainingMeters
                                Text(
                                    remaining?.let { stringResource(R.string.notif_remaining, Formatters.distance(context, it, state.prefs.units)) }
                                        ?: stringResource(R.string.notif_acquiring),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                    Spacer(Modifier.padding(8.dp))
                }
            }

            item {
                Surface(
                    onClick = onSearch,
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                ) {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(14.dp))
                        Text(stringResource(R.string.home_search_hint), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickAction(stringResource(R.string.home_pick_on_map), Icons.Default.Map, onPickOnMap, Modifier.weight(1f))
                    QuickAction(stringResource(R.string.saved_title), Icons.Default.Bookmark, onSaved, Modifier.weight(1f))
                    QuickAction(stringResource(R.string.history_title), Icons.Default.History, onHistory, Modifier.weight(1f))
                }
            }

            item { SectionHeader(stringResource(R.string.home_saved)) }
            if (state.saved.isEmpty()) item { EmptyState(stringResource(R.string.home_saved_empty)) }
            items(state.saved.take(4), key = { "s${it.id}" }) { d ->
                ListRow(d.name, d.address, Icons.Default.Bookmark, onClick = { onDestination(d) })
            }

            item { SectionHeader(stringResource(R.string.home_recent)) }
            if (state.recent.isEmpty()) item { EmptyState(stringResource(R.string.home_recent_empty)) }
            items(state.recent, key = { "r${it.id}" }) { d ->
                ListRow(
                    d.name,
                    d.lastUsedAtMillis?.let { Formatters.dateTime(context, it) } ?: d.address,
                    Icons.Default.Schedule,
                    iconTint = MaterialTheme.colorScheme.primary,
                    onClick = { onDestination(d) },
                )
            }
            item {
                Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.NearMe, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_offline_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun QuickAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier.heightIn(min = 76.dp)) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.padding(2.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1)
        }
    }
}
