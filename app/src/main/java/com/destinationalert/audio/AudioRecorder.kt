package com.destinationalert.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Records short custom alert messages (AAC/M4A) into app-private storage. */
@Singleton
class AudioRecorder @Inject constructor(@ApplicationContext private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var output: File? = null

    val isRecording: Boolean get() = recorder != null

    /** Starts recording; returns false if the microphone is unavailable. Requires RECORD_AUDIO. */
    fun start(): Boolean {
        if (recorder != null) return true
        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val file = File(dir, "message_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(96_000)
            r.setMaxDuration(MAX_DURATION_MILLIS)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            output = file
            true
        } catch (e: IOException) {
            Log.e(TAG, "Recorder prepare failed", e)
            r.release()
            false
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Recorder start failed", e)
            r.release()
            false
        } catch (e: SecurityException) {
            Log.e(TAG, "Microphone permission missing", e)
            r.release()
            false
        }
    }

    /** Stops and returns the recorded file, or null if the recording failed or was too short. */
    fun stop(): File? {
        val r = recorder ?: return null
        recorder = null
        val file = output
        output = null
        return try {
            r.stop()
            file
        } catch (e: RuntimeException) {
            // stop() throws if no valid audio was captured (e.g. tapped stop immediately).
            Log.w(TAG, "Recording too short or failed", e)
            file?.delete()
            null
        } finally {
            r.release()
        }
    }

    private companion object {
        const val TAG = "AudioRecorder"
        const val MAX_DURATION_MILLIS = 15_000
    }
}
