package com.destinationalert.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.destinationalert.data.local.AudioProfileDao
import com.destinationalert.data.local.AudioProfileEntity
import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for user preferences: scalar settings live in DataStore, per-level audio
 * profiles in Room (alongside the user's audio asset library).
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val audioProfileDao: AudioProfileDao,
) {
    val preferences: Flow<UserPreferences> =
        combine(dataStore.data, audioProfileDao.observeAll()) { prefs, profiles -> map(prefs, profiles) }

    suspend fun current(): UserPreferences = preferences.first()

    suspend fun setOnboardingCompleted(done: Boolean) = dataStore.edit { it[ONBOARDING] = done }

    suspend fun setThreshold(threshold: AlertThreshold) {
        val t = UserPreferences.sanitize(threshold)
        dataStore.edit {
            it[distanceKey(t.level)] = t.distanceMeters
            it[etaKey(t.level)] = t.etaSeconds ?: NO_ETA
            it[enabledKey(t.level)] = t.enabled
        }
    }

    suspend fun resetThresholds() = dataStore.edit { prefs ->
        AlertLevel.entries.forEach { l ->
            prefs.remove(distanceKey(l)); prefs.remove(etaKey(l)); prefs.remove(enabledKey(l))
        }
        prefs.remove(ETA_ALERTS)
    }

    suspend fun setEtaAlertsEnabled(enabled: Boolean) = dataStore.edit { it[ETA_ALERTS] = enabled }
    suspend fun setUnits(units: DistanceUnit) = dataStore.edit { it[UNITS] = units.name }
    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit { it[THEME] = mode.name }
    suspend fun setVoiceLanguage(lang: VoiceLanguage) = dataStore.edit { it[VOICE_LANG] = lang.name }
    suspend fun setKeepBreadcrumbs(keep: Boolean) = dataStore.edit { it[KEEP_BREADCRUMBS] = keep }
    suspend fun setUseOnlineRoutes(use: Boolean) = dataStore.edit { it[ONLINE_ROUTES] = use }

    suspend fun setLevelAudio(level: AlertLevel, audio: LevelAudio) {
        audioProfileDao.upsert(
            AudioProfileEntity(
                level = level,
                soundKey = audio.soundKey,
                volume = audio.volume.coerceIn(0f, 1f),
                repeatCount = audio.repeatCount.coerceIn(0, 10),
                vibrate = audio.vibrate,
                speak = audio.speak,
            ),
        )
    }

    /** Restores every preference to defaults (used by "Delete my data"). */
    suspend fun clearAll() {
        dataStore.edit { it.clear() }
        audioProfileDao.deleteAll()
    }

    private fun map(prefs: Preferences, profiles: List<AudioProfileEntity>): UserPreferences {
        val defaults = AlertConfig.DEFAULT
        val thresholds = AlertLevel.entries.map { level ->
            val d = defaults.threshold(level)!!
            AlertThreshold(
                level = level,
                distanceMeters = prefs[distanceKey(level)] ?: d.distanceMeters,
                etaSeconds = when (val stored = prefs[etaKey(level)]) {
                    null -> d.etaSeconds // never set: use the recommended default
                    NO_ETA -> null // explicitly disabled by the user
                    else -> stored
                },
                enabled = prefs[enabledKey(level)] ?: d.enabled,
            )
        }
        val audio = UserPreferences.DEFAULT_LEVEL_AUDIO.toMutableMap()
        profiles.forEach { audio[it.level] = LevelAudio(it.soundKey, it.volume, it.repeatCount, it.vibrate, it.speak) }
        return UserPreferences(
            onboardingCompleted = prefs[ONBOARDING] ?: false,
            alertConfig = AlertConfig(thresholds, etaAlertsEnabled = prefs[ETA_ALERTS] ?: true),
            units = prefs[UNITS].toEnum(DistanceUnit.METRIC),
            themeMode = prefs[THEME].toEnum(ThemeMode.SYSTEM),
            voiceLanguage = prefs[VOICE_LANG].toEnum(VoiceLanguage.ENGLISH),
            levelAudio = audio,
            keepBreadcrumbs = prefs[KEEP_BREADCRUMBS] ?: false,
            useOnlineRoutes = prefs[ONLINE_ROUTES] ?: true,
        )
    }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private companion object {
        const val NO_ETA = -1
        val ONBOARDING = booleanPreferencesKey("onboarding_completed")
        val ETA_ALERTS = booleanPreferencesKey("eta_alerts_enabled")
        val UNITS = stringPreferencesKey("units")
        val THEME = stringPreferencesKey("theme_mode")
        val VOICE_LANG = stringPreferencesKey("voice_language")
        val KEEP_BREADCRUMBS = booleanPreferencesKey("keep_breadcrumbs")
        val ONLINE_ROUTES = booleanPreferencesKey("use_online_routes")
        fun distanceKey(l: AlertLevel) = intPreferencesKey("threshold_${l.name}_distance_m")
        fun etaKey(l: AlertLevel) = intPreferencesKey("threshold_${l.name}_eta_s")
        fun enabledKey(l: AlertLevel) = booleanPreferencesKey("threshold_${l.name}_enabled")
    }
}
