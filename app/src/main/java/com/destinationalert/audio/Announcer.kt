package com.destinationalert.audio

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

enum class VoiceAvailability { AVAILABLE, NEEDS_DOWNLOAD, UNSUPPORTED, ENGINE_UNAVAILABLE }

/**
 * Voice announcements via the device's Text-to-Speech engine. Uses only voices installed on the
 * device, so announcements work offline when an offline voice pack is present (diagnostics tell
 * the user if it is not). Falls back to English if the requested language is unavailable.
 */
@Singleton
class Announcer @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var tts: TextToSpeech? = null
    private var ready: CompletableDeferred<Boolean>? = null

    private suspend fun engine(): TextToSpeech? {
        val existing = ready
        if (existing != null) return if (existing.await()) tts else null
        val deferred = CompletableDeferred<Boolean>()
        ready = deferred
        tts = TextToSpeech(context) { status ->
            if (status != TextToSpeech.SUCCESS) Log.e(TAG, "TTS engine init failed: $status")
            deferred.complete(status == TextToSpeech.SUCCESS)
        }
        val ok = withTimeoutOrNull(5_000) { deferred.await() } ?: false
        if (!ok) {
            shutdown()
            return null
        }
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        return tts
    }

    suspend fun availability(locale: Locale): VoiceAvailability {
        val e = engine() ?: return VoiceAvailability.ENGINE_UNAVAILABLE
        return when (e.isLanguageAvailable(locale)) {
            TextToSpeech.LANG_AVAILABLE, TextToSpeech.LANG_COUNTRY_AVAILABLE, TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE ->
                if (e.voices?.any { it.locale.language == locale.language && !it.isNetworkConnectionRequired } == false) {
                    VoiceAvailability.NEEDS_DOWNLOAD
                } else VoiceAvailability.AVAILABLE
            TextToSpeech.LANG_MISSING_DATA -> VoiceAvailability.NEEDS_DOWNLOAD
            else -> VoiceAvailability.UNSUPPORTED
        }
    }

    /** Speaks [text] and suspends until finished (or ~20 s). Returns false if nothing was spoken. */
    suspend fun speak(text: String, locale: Locale, volume: Float = 1f): Boolean {
        val e = engine() ?: return false
        val lang = e.setLanguage(locale)
        if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "TTS language $locale unavailable ($lang); falling back to English")
            e.setLanguage(Locale.ENGLISH)
        }
        val id = UUID.randomUUID().toString()
        return withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine { cont ->
                e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(true) }
                    @Deprecated("Deprecated in Java")
                    @Suppress("OVERRIDE_DEPRECATION")
                    override fun onError(utteranceId: String?) { if (utteranceId == id && cont.isActive) cont.resume(false) }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        Log.w(TAG, "TTS error $errorCode")
                        if (utteranceId == id && cont.isActive) cont.resume(false)
                    }
                })
                val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f)) }
                val result = e.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
                if (result != TextToSpeech.SUCCESS && cont.isActive) cont.resume(false)
                cont.invokeOnCancellation { e.stop() }
            }
        } ?: false
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = null
    }

    private companion object {
        const val TAG = "Announcer"
    }
}
