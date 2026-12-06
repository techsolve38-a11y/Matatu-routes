package com.destinationalert.audio

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import com.destinationalert.R
import com.destinationalert.data.settings.LevelAudio
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.di.ApplicationScope
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.util.Formatters
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ActiveAlert(
    val journeyId: Long,
    val level: AlertLevel,
    val destinationName: String,
    val remainingMeters: Double,
    val startedAtMillis: Long,
)

/**
 * Plays one alert: vibration + sound + voice announcement according to the level's audio profile.
 *
 * Sequence: sound (once) → spoken announcement → remaining repeats, or a loop for "until stopped".
 * Only one alert plays at a time; a newer alert replaces an older one.
 */
@Singleton
class AlertDispatcher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val player: AlarmPlayer,
    private val announcer: Announcer,
    private val vibrator: AlertVibrator,
    private val catalog: SoundCatalog,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _active = MutableStateFlow<ActiveAlert?>(null)
    val active: StateFlow<ActiveAlert?> = _active.asStateFlow()
    private var job: Job? = null

    fun fire(alert: ActiveAlert, prefs: UserPreferences) {
        val audio = prefs.audioFor(alert.level)
        _active.value = alert
        play(alert.level, audio, prefs, announcement(alert, prefs)) { _active.compareAndSet(alert, null) }
    }

    /** Signal-lost advisory: a short tone + voice, never looped. */
    fun warnSignalLost(destinationName: String, prefs: UserPreferences) {
        val audio = prefs.audioFor(AlertLevel.EARLY).copy(repeatCount = 1)
        val text = voiceContext(prefs).getString(R.string.voice_signal_lost, destinationName)
        play(AlertLevel.EARLY, audio, prefs, text) {}
    }

    /** Preview from the audio settings screen (never loops for more than one play). */
    fun preview(level: AlertLevel, audio: LevelAudio, prefs: UserPreferences) {
        val sample = ActiveAlert(0, level, context.getString(R.string.preview_destination), 1000.0, 0)
        play(level, audio.copy(repeatCount = 1), prefs, announcement(sample, prefs)) {}
    }

    fun stop() {
        job?.cancel()
        job = null
        _active.value = null
    }

    private fun play(level: AlertLevel, audio: LevelAudio, prefs: UserPreferences, text: String, onDone: () -> Unit) {
        job?.cancel()
        job = scope.launch {
            val loop = audio.repeatCount == 0
            try {
                if (audio.vibrate) vibrator.vibrate(level, loop)
                if (level == AlertLevel.FINAL) player.ensureAudibleAlarmVolume()
                val uri = catalog.resolve(SoundKey.parse(audio.soundKey))
                val locale = Locale.forLanguageTag(prefs.voiceLanguage.tag)
                if (uri != null) player.play(uri, audio.volume, times = 1)
                if (audio.speak) announcer.speak(text, locale, audio.volume)
                when {
                    uri != null && loop -> player.play(uri, audio.volume, times = 0)
                    uri != null && audio.repeatCount > 1 -> player.play(uri, audio.volume, times = audio.repeatCount - 1)
                    uri == null && loop && audio.speak -> repeat(5) {
                        delay(6_000)
                        announcer.speak(text, locale, audio.volume)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never let an audio failure crash the journey service; the notification still shows.
                Log.e(TAG, "Alert playback failed", e)
            } finally {
                withContext(NonCancellable) {
                    if (loop) vibrator.cancel()
                    announcer.stop()
                    player.abandonFocus()
                    player.restoreAlarmVolume()
                    onDone()
                }
            }
        }
    }

    private fun announcement(alert: ActiveAlert, prefs: UserPreferences): String {
        val vc = voiceContext(prefs)
        val distance = Formatters.spokenDistance(vc, alert.remainingMeters, prefs.units)
        return when (alert.level) {
            AlertLevel.EARLY -> vc.getString(R.string.voice_early, alert.destinationName, distance)
            AlertLevel.PREPARE -> vc.getString(R.string.voice_prepare, alert.destinationName, distance)
            AlertLevel.FINAL -> vc.getString(R.string.voice_final, alert.destinationName)
        }
    }

    /** Resources in the voice language, independent of the UI language. */
    private fun voiceContext(prefs: UserPreferences): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(prefs.voiceLanguage.tag))
        return context.createConfigurationContext(config)
    }

    private companion object {
        const val TAG = "AlertDispatcher"
    }
}
