package com.destinationalert.data.settings

import com.destinationalert.domain.model.AlertConfig
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.domain.model.AlertThreshold

enum class DistanceUnit { METRIC, IMPERIAL }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Language for voice announcements (independent of the system UI language). */
enum class VoiceLanguage(val tag: String) { ENGLISH("en"), SWAHILI("sw") }

/**
 * Audio behaviour for one alert level.
 *
 * @param soundKey identifies the sound: see [com.destinationalert.audio.SoundKey].
 */
data class LevelAudio(
    val soundKey: String,
    val volume: Float,
    /** Times the sound is played; 0 = loop until the user stops it. */
    val repeatCount: Int,
    val vibrate: Boolean,
    val speak: Boolean,
)

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val alertConfig: AlertConfig = AlertConfig.DEFAULT,
    val units: DistanceUnit = DistanceUnit.METRIC,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val voiceLanguage: VoiceLanguage = VoiceLanguage.ENGLISH,
    val levelAudio: Map<AlertLevel, LevelAudio> = DEFAULT_LEVEL_AUDIO,
    /** Keep sparse journey breadcrumbs for 24 h after a journey (diagnostics). Off by default. */
    val keepBreadcrumbs: Boolean = false,
    /** Fetch a route from the routing service when online, for route-aware distance and ETA. */
    val useOnlineRoutes: Boolean = true,
) {
    fun audioFor(level: AlertLevel): LevelAudio = levelAudio[level] ?: DEFAULT_LEVEL_AUDIO.getValue(level)

    companion object {
        val DEFAULT_LEVEL_AUDIO = mapOf(
            AlertLevel.EARLY to LevelAudio("builtin:gentle", volume = 0.8f, repeatCount = 1, vibrate = true, speak = true),
            AlertLevel.PREPARE to LevelAudio("builtin:chime", volume = 0.9f, repeatCount = 2, vibrate = true, speak = true),
            AlertLevel.FINAL to LevelAudio("builtin:pulse", volume = 1.0f, repeatCount = 0, vibrate = true, speak = true),
        )

        /** Bounds enforced by the settings UI and repository. */
        val DISTANCE_RANGE_METERS = 100..20_000
        val ETA_RANGE_SECONDS = 30..60 * 60

        fun sanitize(t: AlertThreshold): AlertThreshold = t.copy(
            distanceMeters = t.distanceMeters.coerceIn(DISTANCE_RANGE_METERS),
            etaSeconds = t.etaSeconds?.coerceIn(ETA_RANGE_SECONDS),
        )
    }
}
