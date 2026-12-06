package com.destinationalert.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.destinationalert.R
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.model.AlertTrigger
import com.destinationalert.domain.model.JourneyWithEvents
import com.destinationalert.domain.repository.JourneyRepository
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.EmptyState
import com.destinationalert.ui.components.levelTitle
import com.destinationalert.ui.theme.LocalStatusColors
import com.destinationalert.util.Formatters
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(private val repo: JourneyRepository, settings: SettingsRepository) : ViewModel() {
    val history = repo.observeHistory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val prefs = settings.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())
    fun clear() = viewModelScope.launch { repo.deleteHistory() }
}

@Composable
fun HistoryScreen(onBack: () -> Unit, viewModel: HistoryViewModel = hiltViewModel()) {
    val history by viewModel.history.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.history_title), onBack) {
            if (history.isNotEmpty()) IconButton(onClick = { confirm = true }) {
                Icon(Icons.Default.DeleteSweep, contentDescription = stringResource(R.string.history_clear))
            }
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            if (history.isEmpty()) item { EmptyState(stringResource(R.string.history_empty)) }
            items(history, key = { it.journey.id }) { HistoryCard(it, prefs) }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.history_clear)) },
            text = { Text(stringResource(R.string.history_clear_body)) },
            confirmButton = { TextButton(onClick = { viewModel.clear(); confirm = false }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
private fun HistoryCard(item: JourneyWithEvents, prefs: UserPreferences) {
    val context = LocalContext.current
    val j = item.journey
    val colors = LocalStatusColors.current
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            Row {
                Text(j.destination.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    stringResource(if (j.status == JourneyStatus.COMPLETED) R.string.status_completed else R.string.status_cancelled),
                    color = if (j.status == JourneyStatus.COMPLETED) colors.ok else colors.warning,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(
                (j.startedAtMillis ?: j.createdAtMillis).let { Formatters.dateTime(context, it) } +
                    (j.durationMillis?.let { " · " + Formatters.duration(context, it / 1000) } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            item.events.forEach { e ->
                val trigger = stringResource(
                    when (e.trigger) {
                        AlertTrigger.DISTANCE -> R.string.trigger_distance
                        AlertTrigger.ETA -> R.string.trigger_eta
                        AlertTrigger.GEOFENCE -> R.string.trigger_geofence
                    },
                )
                Text(
                    "• ${levelTitle(e.level)} — ${Formatters.distance(context, e.remainingMeters, prefs.units)} ($trigger), ${Formatters.clockTime(context, e.triggeredAtMillis)}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
