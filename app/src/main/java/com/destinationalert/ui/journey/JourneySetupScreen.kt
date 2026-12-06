package com.destinationalert.ui.journey

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.destinationalert.BuildConfig
import com.destinationalert.R
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.Destination
import com.destinationalert.location.LocationPermissions
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.InfoCard
import com.destinationalert.ui.components.ListRow
import com.destinationalert.ui.components.PrimaryButton
import com.destinationalert.ui.components.SecondaryButton
import com.destinationalert.ui.components.SectionHeader
import com.destinationalert.ui.components.ThresholdEditor
import com.destinationalert.ui.components.levelTitle
import com.destinationalert.util.Formatters
import java.util.Locale

@Composable
fun JourneySetupScreen(
    destination: Destination,
    onBack: () -> Unit,
    onAudioSettings: () -> Unit,
    onStarted: () -> Unit,
    viewModel: JourneySetupViewModel = hiltViewModel(),
) {
    LaunchedEffect(destination) { viewModel.init(destination) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingSimulate by remember { mutableStateOf(false) }

    LaunchedEffect(event) {
        when (event) {
            is SetupEvent.Started, SetupEvent.AlreadyActive -> {
                viewModel.consumeEvent()
                onStarted()
            }
            null -> Unit
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (LocationPermissions.hasFine(context)) {
            viewModel.refreshOrigin()
            viewModel.start(pendingSimulate)
        } else {
            permissionDenied = true
        }
    }

    fun requestStart(simulate: Boolean) {
        pendingSimulate = simulate
        if (LocationPermissions.hasFine(context) && LocationPermissions.hasNotifications(context)) viewModel.start(simulate)
        else permissionLauncher.launch(LocationPermissions.journeyPermissions)
    }

    val dest = state.destination ?: return
    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.setup_title), onBack) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = stringResource(if (state.starting) R.string.setup_starting else R.string.setup_start),
                        icon = Icons.Default.PlayArrow,
                        enabled = !state.starting && dest.name.isNotBlank(),
                        onClick = { requestStart(simulate = false) },
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    )
                    if (BuildConfig.SIMULATION_AVAILABLE) {
                        SecondaryButton(stringResource(R.string.setup_simulate), { requestStart(simulate = true) }, icon = Icons.Default.BugReport, enabled = !state.starting)
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            OutlinedTextField(
                value = dest.name,
                onValueChange = viewModel::rename,
                label = { Text(stringResource(R.string.setup_destination_name)) },
                leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                dest.address ?: String.format(Locale.US, "%.5f, %.5f", dest.point.latitude, dest.point.longitude),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            state.straightLineFromHereMeters?.let {
                Text(
                    stringResource(R.string.setup_straight_line, Formatters.distance(context, it, state.prefs.units)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.setup_save_place), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = dest.isSaved, onCheckedChange = viewModel::setSaved)
            }

            if (!LocationPermissions.isLocationEnabled(context)) {
                InfoCard(
                    stringResource(R.string.setup_location_off_title), stringResource(R.string.setup_location_off_body), Icons.Default.GpsOff,
                    Modifier.padding(top = 12.dp),
                    container = MaterialTheme.colorScheme.tertiaryContainer, content = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text(stringResource(R.string.action_open_settings)) }
                }
            }

            SectionHeader(stringResource(R.string.setup_alerts))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.setup_eta_alerts), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.setup_eta_alerts_sub), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.prefs.alertConfig.etaAlertsEnabled, onCheckedChange = viewModel::setEtaAlerts)
            }
            Spacer(Modifier.padding(4.dp))
            state.prefs.alertConfig.thresholds.forEach { t ->
                ThresholdEditor(t, state.prefs.units, state.prefs.alertConfig.etaAlertsEnabled, viewModel::setThreshold, Modifier.padding(vertical = 6.dp))
            }
            Text(stringResource(R.string.setup_thresholds_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            SectionHeader(stringResource(R.string.setup_sounds))
            AlertLevel.entries.forEach { level ->
                ListRow(
                    title = levelTitle(level),
                    subtitle = state.soundLabels[level],
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    onClick = onAudioSettings,
                    trailing = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                )
            }
            if (Build.VERSION.SDK_INT >= 34 && !context.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()) {
                InfoCard(
                    stringResource(R.string.setup_fsi_title), stringResource(R.string.setup_fsi_body), Icons.Default.Warning,
                    Modifier.padding(vertical = 12.dp),
                    container = MaterialTheme.colorScheme.tertiaryContainer, content = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:${context.packageName}")))
                    }) { Text(stringResource(R.string.action_open_settings)) }
                }
            }
            Spacer(Modifier.padding(12.dp))
        }
    }

    if (permissionDenied) {
        AlertDialog(
            onDismissRequest = { permissionDenied = false },
            title = { Text(stringResource(R.string.perm_denied_title)) },
            text = { Text(stringResource(R.string.perm_denied_body)) },
            confirmButton = {
                TextButton(onClick = {
                    permissionDenied = false
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")))
                }) { Text(stringResource(R.string.action_open_settings)) }
            },
            dismissButton = { TextButton(onClick = { permissionDenied = false }) { Text(stringResource(R.string.action_not_now)) } },
        )
    }
}
