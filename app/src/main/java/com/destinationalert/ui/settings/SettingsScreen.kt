package com.destinationalert.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.destinationalert.BuildConfig
import com.destinationalert.R
import com.destinationalert.data.settings.DistanceUnit
import com.destinationalert.data.settings.ThemeMode
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.ListRow
import com.destinationalert.ui.components.SectionHeader
import com.destinationalert.ui.components.ThresholdEditor

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAudio: () -> Unit,
    onDiagnostics: () -> Unit,
    onPrivacy: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val chevron: @Composable () -> Unit = { Icon(Icons.Default.ChevronRight, contentDescription = null) }
    Scaffold(topBar = { AppTopBar(stringResource(R.string.settings_title), onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionHeader(stringResource(R.string.settings_default_alerts))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.setup_eta_alerts), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.setup_eta_alerts_sub), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = prefs.alertConfig.etaAlertsEnabled, onCheckedChange = { viewModel.setEtaAlerts(it) })
            }
            prefs.alertConfig.thresholds.forEach { t ->
                ThresholdEditor(t, prefs.units, prefs.alertConfig.etaAlertsEnabled, { viewModel.setThreshold(it) }, Modifier.padding(vertical = 6.dp))
            }
            TextButton(onClick = { viewModel.resetThresholds() }) { Text(stringResource(R.string.settings_reset_alerts)) }

            SectionHeader(stringResource(R.string.settings_sound_voice))
            ListRow(stringResource(R.string.audio_title), stringResource(R.string.settings_audio_sub), Icons.AutoMirrored.Filled.VolumeUp, onClick = onAudio, trailing = chevron)

            SectionHeader(stringResource(R.string.settings_display))
            Text(stringResource(R.string.settings_units), style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(prefs.units == DistanceUnit.METRIC, { viewModel.setUnits(DistanceUnit.METRIC) }, { Text(stringResource(R.string.units_metric)) }, Modifier.heightIn(min = 48.dp))
                FilterChip(prefs.units == DistanceUnit.IMPERIAL, { viewModel.setUnits(DistanceUnit.IMPERIAL) }, { Text(stringResource(R.string.units_imperial)) }, Modifier.heightIn(min = 48.dp))
            }
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        prefs.themeMode == mode, { viewModel.setTheme(mode) },
                        { Text(stringResource(when (mode) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark })) },
                        Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            Text(stringResource(R.string.settings_language_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))

            SectionHeader(stringResource(R.string.settings_online))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_online_routes), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.settings_online_routes_sub), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = prefs.useOnlineRoutes, onCheckedChange = { viewModel.setUseOnlineRoutes(it) })
            }

            SectionHeader(stringResource(R.string.settings_reliability))
            ListRow(stringResource(R.string.diag_title), stringResource(R.string.settings_diag_sub), Icons.Default.BatteryAlert, onClick = onDiagnostics, trailing = chevron)
            ListRow(stringResource(R.string.privacy_title), stringResource(R.string.settings_privacy_sub), Icons.Default.PrivacyTip, onClick = onPrivacy, trailing = chevron)
            ListRow(stringResource(R.string.settings_about), stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), Icons.Default.Info)
        }
    }
}
