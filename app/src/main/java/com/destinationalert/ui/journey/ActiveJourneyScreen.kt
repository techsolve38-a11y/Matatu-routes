package com.destinationalert.ui.journey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.destinationalert.R
import com.destinationalert.domain.engine.JourneyStatus
import com.destinationalert.domain.model.DistanceKind
import com.destinationalert.domain.model.SignalState
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.InfoCard
import com.destinationalert.ui.components.PrimaryButton
import com.destinationalert.ui.components.SecondaryButton
import com.destinationalert.ui.components.levelTitle
import com.destinationalert.ui.theme.LocalStatusColors
import com.destinationalert.util.Formatters

@Composable
fun ActiveJourneyScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    viewModel: ActiveJourneyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmCancel by remember { mutableStateOf(false) }

    LaunchedEffect(state.loaded, state.journey) {
        if (state.loaded && state.journey == null) onFinished()
    }
    LaunchedEffect(state.journey?.id) { viewModel.ensureServiceRunning() }

    val journey = state.journey ?: return
    val progress = state.live?.progress
    val status = journey.status
    val colors = LocalStatusColors.current

    Scaffold(topBar = { AppTopBar(stringResource(R.string.active_title), onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.live?.simulated == true) {
                InfoCard(stringResource(R.string.active_simulation_title), stringResource(R.string.active_simulation_body), Icons.Default.Route,
                    container = MaterialTheme.colorScheme.tertiaryContainer, content = MaterialTheme.colorScheme.onTertiaryContainer)
            }

            state.alert?.let { alert ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary)) {
                    Column(Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Assertive }) {
                        Text(levelTitle(alert.level), style = MaterialTheme.typography.titleLarge)
                        PrimaryButton(stringResource(R.string.action_stop_alarm), viewModel::stopAlarm, Modifier.padding(top = 8.dp), icon = Icons.AutoMirrored.Filled.VolumeOff)
                    }
                }
            }

            Text(stringResource(R.string.active_heading_to), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(journey.destination.name, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val remaining = progress?.remaining
                    Text(
                        remaining?.let { Formatters.distance(context, it.meters, state.prefs.units) } ?: "—",
                        style = MaterialTheme.typography.displaySmall,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        when {
                            remaining == null -> stringResource(R.string.notif_acquiring)
                            remaining.kind == DistanceKind.ROUTE -> stringResource(R.string.active_by_road)
                            else -> stringResource(R.string.active_straight_line)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.padding(6.dp))
                    val eta = progress?.eta
                    Text(
                        when {
                            eta == null || eta.seconds == null -> stringResource(R.string.active_eta_unavailable)
                            eta.isTrusted -> stringResource(
                                R.string.active_eta,
                                Formatters.duration(context, eta.seconds!!),
                                Formatters.clockTime(context, System.currentTimeMillis() + eta.seconds!! * 1000),
                            )
                            else -> stringResource(R.string.active_eta_approx, Formatters.duration(context, eta.seconds!!))
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val (signalText, signalIcon, signalColor) = when (progress?.signal) {
                    SignalState.OK -> Triple(R.string.signal_ok, Icons.Default.GpsFixed, colors.ok)
                    SignalState.WEAK -> Triple(R.string.signal_weak, Icons.Default.GpsNotFixed, colors.warning)
                    SignalState.LOST -> Triple(R.string.signal_lost, Icons.Default.GpsOff, colors.danger)
                    SignalState.ACQUIRING, null -> Triple(R.string.signal_acquiring, Icons.Default.GpsNotFixed, colors.warning)
                }
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(signalText)) },
                    leadingIcon = { Icon(signalIcon, contentDescription = null, tint = signalColor) },
                    colors = AssistChipDefaults.assistChipColors(),
                )
                val statusText = when (status) {
                    JourneyStatus.ACTIVE -> R.string.status_monitoring
                    JourneyStatus.PAUSED -> R.string.status_paused
                    JourneyStatus.ARRIVED -> R.string.status_arrived
                    else -> R.string.status_monitoring
                }
                AssistChip(onClick = {}, label = { Text(stringResource(statusText)) })
            }
            if (progress?.routeDeviated == true) {
                Text(stringResource(R.string.active_deviated), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Text(stringResource(R.string.active_lock_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (status == JourneyStatus.ARRIVED) {
                PrimaryButton(stringResource(R.string.active_complete), viewModel::complete, icon = Icons.Default.CheckCircle,
                    containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary)
            } else {
                if (status == JourneyStatus.PAUSED) {
                    PrimaryButton(stringResource(R.string.action_resume), viewModel::resume, icon = Icons.Default.PlayArrow)
                } else {
                    SecondaryButton(stringResource(R.string.action_pause), viewModel::pause, icon = Icons.Default.Pause)
                }
                SecondaryButton(stringResource(R.string.action_complete), viewModel::complete, icon = Icons.Default.CheckCircle)
            }
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { confirmCancel = true }) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = colors.danger)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_cancel_journey), color = colors.danger)
                }
            }
        }
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(stringResource(R.string.cancel_confirm_title)) },
            text = { Text(stringResource(R.string.cancel_confirm_body)) },
            confirmButton = { TextButton(onClick = { confirmCancel = false; viewModel.cancel() }) { Text(stringResource(R.string.action_cancel_journey)) } },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(R.string.action_keep_monitoring)) } },
        )
    }
}
