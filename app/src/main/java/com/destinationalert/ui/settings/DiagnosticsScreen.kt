package com.destinationalert.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.destinationalert.BuildConfig
import com.destinationalert.R
import com.destinationalert.audio.VoiceAvailability
import com.destinationalert.location.LocationPermissions
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.InfoCard
import com.destinationalert.ui.components.ListRow
import com.destinationalert.ui.components.PrimaryButton
import com.destinationalert.ui.components.SecondaryButton
import com.destinationalert.ui.components.SectionHeader
import com.destinationalert.ui.theme.LocalStatusColors
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

enum class CheckLevel { OK, WARN, FAIL }

@Composable
fun DiagnosticsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val voice by viewModel.voice.collectAsStateWithLifecycle()
    // Re-evaluate checks whenever the user returns from a system settings screen.
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            refresh++
            viewModel.refreshVoice()
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    Scaffold(topBar = { AppTopBar(stringResource(R.string.diag_title), onBack) }) { padding ->
        // `refresh` is read so recomposition re-runs the checks below.
        @Suppress("UNUSED_EXPRESSION") refresh
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            SectionHeader(stringResource(R.string.diag_required))
            Check(
                R.string.diag_location, if (LocationPermissions.hasFine(context)) CheckLevel.OK else CheckLevel.FAIL, R.string.diag_location_sub,
            ) { permissions.launch(LocationPermissions.journeyPermissions) }
            Check(
                R.string.diag_location_services, if (LocationPermissions.isLocationEnabled(context)) CheckLevel.OK else CheckLevel.FAIL, R.string.diag_location_services_sub,
            ) { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            Check(
                R.string.diag_notifications, if (LocationPermissions.hasNotifications(context)) CheckLevel.OK else CheckLevel.FAIL, R.string.diag_notifications_sub,
            ) { openAppSettings(context) }
            if (Build.VERSION.SDK_INT >= 34) {
                val fsi = context.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()
                Check(R.string.diag_fullscreen, if (fsi) CheckLevel.OK else CheckLevel.WARN, R.string.diag_fullscreen_sub) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
                }
            }

            SectionHeader(stringResource(R.string.diag_reliability))
            Check(
                R.string.diag_battery, if (LocationPermissions.isIgnoringBatteryOptimizations(context)) CheckLevel.OK else CheckLevel.WARN, R.string.diag_battery_sub,
            ) { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            Check(
                R.string.diag_background, if (LocationPermissions.hasBackground(context)) CheckLevel.OK else CheckLevel.WARN, R.string.diag_background_sub,
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && LocationPermissions.hasFine(context)) {
                    background.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                } else openAppSettings(context)
            }
            manufacturerAdvice()?.let { advice ->
                InfoCard(stringResource(R.string.diag_manufacturer_title, Build.MANUFACTURER.replaceFirstChar { it.uppercase() }), stringResource(advice), Icons.Default.Warning,
                    Modifier.padding(vertical = 8.dp), container = MaterialTheme.colorScheme.tertiaryContainer, content = MaterialTheme.colorScheme.onTertiaryContainer)
            }

            SectionHeader(stringResource(R.string.diag_sound))
            val volume = viewModel.alarmVolume()
            Check(R.string.diag_alarm_volume, if (volume >= 0.5f) CheckLevel.OK else CheckLevel.WARN, R.string.diag_alarm_volume_sub, null)
            Check(
                R.string.diag_voice,
                when (voice) { VoiceAvailability.AVAILABLE -> CheckLevel.OK; null -> CheckLevel.WARN; else -> CheckLevel.WARN },
                when (voice) {
                    VoiceAvailability.AVAILABLE -> R.string.diag_voice_ok
                    VoiceAvailability.NEEDS_DOWNLOAD -> R.string.diag_voice_download
                    VoiceAvailability.UNSUPPORTED -> R.string.diag_voice_unsupported
                    VoiceAvailability.ENGINE_UNAVAILABLE, null -> R.string.diag_voice_engine
                },
            ) { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            PrimaryButton(stringResource(R.string.diag_test_alarm), viewModel::testAlarm, Modifier.padding(top = 8.dp), icon = Icons.Default.NotificationsActive)
            SecondaryButton(stringResource(R.string.audio_stop), viewModel::stopAlarm, Modifier.padding(top = 8.dp))

            SectionHeader(stringResource(R.string.diag_services))
            val play = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
            Check(R.string.diag_play_services, if (play) CheckLevel.OK else CheckLevel.FAIL, R.string.diag_play_services_sub, null)
            Check(R.string.diag_maps_key, if (BuildConfig.MAPS_API_KEY.isNotBlank()) CheckLevel.OK else CheckLevel.WARN, R.string.diag_maps_key_sub, null)
        }
    }
}

@Composable
private fun Check(title: Int, level: CheckLevel, subtitle: Int, onFix: (() -> Unit)?) {
    val colors = LocalStatusColors.current
    val (icon, tint) = when (level) {
        CheckLevel.OK -> Icons.Default.CheckCircle to colors.ok
        CheckLevel.WARN -> Icons.Default.Warning to colors.warning
        CheckLevel.FAIL -> Icons.Default.Error to colors.danger
    }
    ListRow(
        title = stringResource(title),
        subtitle = stringResource(subtitle),
        icon = icon,
        iconTint = tint,
        trailing = if (level != CheckLevel.OK && onFix != null) ({ TextButton(onClick = onFix) { Text(stringResource(R.string.action_fix)) } }) else null,
    )
}

private fun openAppSettings(context: Context) =
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))

/** Extra guidance for manufacturers popular in Kenya that are known to kill background apps. */
private fun manufacturerAdvice(): Int? = when (Build.MANUFACTURER.lowercase()) {
    "tecno", "infinix", "itel" -> R.string.diag_oem_transsion
    "xiaomi", "redmi", "poco" -> R.string.diag_oem_xiaomi
    "samsung" -> R.string.diag_oem_samsung
    "oppo", "realme", "oneplus" -> R.string.diag_oem_oppo
    "huawei", "honor" -> R.string.diag_oem_huawei
    "vivo" -> R.string.diag_oem_vivo
    else -> null
}
