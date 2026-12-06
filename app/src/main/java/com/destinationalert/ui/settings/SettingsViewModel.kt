package com.destinationalert.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.audio.AlarmPlayer
import com.destinationalert.audio.AlertDispatcher
import com.destinationalert.audio.Announcer
import com.destinationalert.audio.VoiceAvailability
import com.destinationalert.data.local.AppDatabase
import com.destinationalert.data.settings.DistanceUnit
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.ThemeMode
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold
import com.destinationalert.domain.repository.JourneyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val journeys: JourneyRepository,
    private val controller: com.destinationalert.service.JourneyController,
    private val db: AppDatabase,
    private val dispatcher: AlertDispatcher,
    private val announcer: Announcer,
    private val player: AlarmPlayer,
) : ViewModel() {
    val prefs: StateFlow<UserPreferences> = settings.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    private val _voice = MutableStateFlow<VoiceAvailability?>(null)
    val voice: StateFlow<VoiceAvailability?> = _voice.asStateFlow()

    fun setThreshold(t: AlertThreshold) = viewModelScope.launch { settings.setThreshold(t) }
    fun setEtaAlerts(b: Boolean) = viewModelScope.launch { settings.setEtaAlertsEnabled(b) }
    fun resetThresholds() = viewModelScope.launch { settings.resetThresholds() }
    fun setUnits(u: DistanceUnit) = viewModelScope.launch { settings.setUnits(u) }
    fun setTheme(t: ThemeMode) = viewModelScope.launch { settings.setThemeMode(t) }
    fun setKeepBreadcrumbs(b: Boolean) = viewModelScope.launch { settings.setKeepBreadcrumbs(b) }
    fun setUseOnlineRoutes(b: Boolean) = viewModelScope.launch { settings.setUseOnlineRoutes(b) }

    fun refreshVoice() = viewModelScope.launch {
        _voice.value = announcer.availability(Locale.forLanguageTag(prefs.value.voiceLanguage.tag))
    }

    fun alarmVolume(): Float = player.alarmVolumeFraction()

    fun testAlarm() = dispatcher.preview(AlertLevel.FINAL, prefs.value.audioFor(AlertLevel.FINAL), prefs.value)
    fun stopAlarm() = dispatcher.stop()

    /**
     * "Delete my data": removes journey history, saved and recent places, breadcrumbs, recordings,
     * imported-audio references and all preferences. An active journey is cancelled first.
     */
    fun deleteAllData(onDone: () -> Unit) = viewModelScope.launch {
        // Go through the controller (the single status writer) so the service, alarm, notification
        // and geofences are all torn down before the tables are wiped.
        journeys.getActive()?.let { controller.cancel(it.id) }
        dispatcher.stop()
        withContext(Dispatchers.IO) {
            db.clearAllTables()
            File(context.filesDir, "recordings").deleteRecursively()
        }
        context.contentResolver.persistedUriPermissions.forEach {
            context.contentResolver.releasePersistableUriPermission(it.uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        settings.clearAll()
        onDone()
    }
}
