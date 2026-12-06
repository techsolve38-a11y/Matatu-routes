package com.destinationalert.audio

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Plays alert sounds with Media3 ExoPlayer on the **alarm** audio stream:
 *  * routed to the loudspeaker even when headphones are connected (Android plays alarm-usage
 *    audio on both), and not paused when headphones are unplugged;
 *  * takes transient audio focus explicitly, so music/podcast apps pause and resume afterwards;
 *  * falls back to a bundled tone if a user file is missing or its permission was revoked, so an
 *    alert is never silent because of a bad file.
 *
 * All ExoPlayer calls happen on the main thread.
 */
@Singleton
class AlarmPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalog: SoundCatalog,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var player: ExoPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var savedAlarmVolume: Int? = null

    private val platformAttributes = android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_ALARM)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /**
     * Plays [uri] [times] times (0 = loop until [stop] or [maxLoopMillis]) and suspends until done.
     * Cancelling the calling coroutine stops playback.
     */
    suspend fun play(uri: Uri, volume: Float, times: Int, maxLoopMillis: Long = 5 * 60_000L) = withContext(Dispatchers.Main) {
        requestFocus()
        try {
            val ok = playInternal(uri, volume, times, maxLoopMillis)
            if (!ok && uri != catalog.fallbackUri) {
                Log.w(TAG, "Falling back to built-in tone after playback failure of $uri")
                playInternal(catalog.fallbackUri, volume, times, maxLoopMillis)
            }
        } finally {
            releasePlayer()
        }
    }

    /** Returns false if playback failed. */
    private suspend fun playInternal(uri: Uri, volume: Float, times: Int, maxLoopMillis: Long): Boolean {
        val exo = ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_SONIFICATION).build(),
                /* handleAudioFocus = */ false,
            )
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        releasePlayer()
        player = exo
        exo.volume = volume.coerceIn(0f, 1f)
        if (times <= 0) {
            exo.setMediaItem(MediaItem.fromUri(uri))
            exo.repeatMode = Player.REPEAT_MODE_ONE
        } else {
            exo.setMediaItems(List(times) { MediaItem.fromUri(uri) })
            exo.repeatMode = Player.REPEAT_MODE_OFF
        }
        return suspendCancellableCoroutine { cont ->
            val stopLoop = Runnable { if (cont.isActive) { exo.stop(); cont.resume(true) } }
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            exo.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED && cont.isActive) {
                        handler.removeCallbacks(stopLoop)
                        cont.resume(true)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "Alarm playback error for $uri", error)
                    handler.removeCallbacks(stopLoop)
                    if (cont.isActive) cont.resume(false)
                }
            })
            if (times <= 0) handler.postDelayed(stopLoop, maxLoopMillis)
            cont.invokeOnCancellation {
                handler.removeCallbacks(stopLoop)
                handler.post { exo.stop() }
            }
            exo.prepare()
            exo.play()
        }
    }

    /**
     * If the alarm stream is muted, temporarily raise it so the final alert is audible.
     * Restored by [restoreAlarmVolume].
     */
    fun ensureAudibleAlarmVolume(minFraction: Float = 0.6f) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        val min = (max * minFraction).toInt().coerceAtLeast(1)
        if (current < min) {
            try {
                savedAlarmVolume = current
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, min, 0)
            } catch (e: SecurityException) {
                // Do Not Disturb policy may forbid volume changes; the alert still vibrates and shows.
                Log.w(TAG, "Cannot raise alarm volume", e)
                savedAlarmVolume = null
            }
        }
    }

    fun restoreAlarmVolume() {
        val saved = savedAlarmVolume ?: return
        savedAlarmVolume = null
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, saved, 0)
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot restore alarm volume", e)
        }
    }

    fun alarmVolumeFraction(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
        return audioManager.getStreamVolume(AudioManager.STREAM_ALARM).toFloat() / max
    }

    private fun requestFocus() {
        if (focusRequest != null) return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(platformAttributes)
            .setOnAudioFocusChangeListener { /* Alarms keep playing through focus changes (e.g. calls ducking). */ }
            .build()
        val result = audioManager.requestAudioFocus(req)
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            // E.g. during a phone call. Play anyway: missing the stop matters more than overlap.
            Log.w(TAG, "Audio focus not granted ($result); playing alert regardless")
        }
        focusRequest = req
    }

    /** Releases audio focus. Call when the whole alert sequence (sound + voice) is finished. */
    fun abandonFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    private companion object {
        const val TAG = "AlarmPlayer"
    }
}
