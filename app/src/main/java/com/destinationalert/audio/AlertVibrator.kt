package com.destinationalert.audio

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.destinationalert.domain.model.AlertLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Distinct vibration patterns per alert level, so a passenger can tell them apart in a pocket. */
@Singleton
class AlertVibrator @Inject constructor(@ApplicationContext context: Context) {

    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    val hasVibrator: Boolean get() = vibrator.hasVibrator()

    fun vibrate(level: AlertLevel, loop: Boolean) {
        if (!vibrator.hasVibrator()) return
        val (timings, repeatFrom) = when (level) {
            AlertLevel.EARLY -> longArrayOf(0, 250, 200, 250) to -1
            AlertLevel.PREPARE -> longArrayOf(0, 400, 200, 400, 200, 400) to -1
            AlertLevel.FINAL -> longArrayOf(0, 800, 300, 800, 300, 800, 1200) to 0
        }
        val effect = VibrationEffect.createWaveform(timings, if (loop) repeatFrom.coerceAtLeast(0) else -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build())
        }
    }

    fun cancel() = vibrator.cancel()
}
