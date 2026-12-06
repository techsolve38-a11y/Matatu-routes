package com.destinationalert.audio

import android.content.ContentResolver
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.destinationalert.R
import com.destinationalert.data.local.AudioAssetDao
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sound identifiers persisted in preferences:
 *  * `builtin:<id>` – tones bundled with the app (always available offline),
 *  * `system:alarm` – the device's default alarm sound,
 *  * `asset:<id>`   – a user music file or recording from the audio library,
 *  * `none`         – no sound (vibration and/or voice only).
 */
sealed interface SoundKey {
    val key: String

    data class Builtin(val id: String) : SoundKey { override val key get() = "builtin:$id" }
    data object SystemAlarm : SoundKey { override val key = "system:alarm" }
    data class Asset(val id: Long) : SoundKey { override val key get() = "asset:$id" }
    data object None : SoundKey { override val key = "none" }

    companion object {
        fun parse(key: String): SoundKey = when {
            key.startsWith("builtin:") -> Builtin(key.removePrefix("builtin:"))
            key == SystemAlarm.key -> SystemAlarm
            key.startsWith("asset:") -> key.removePrefix("asset:").toLongOrNull()?.let { Asset(it) } ?: Builtin(BuiltinTone.PULSE.id)
            key == None.key -> None
            else -> Builtin(BuiltinTone.PULSE.id)
        }
    }
}

enum class BuiltinTone(val id: String, @RawRes val res: Int, @StringRes val label: Int) {
    CHIME("chime", R.raw.tone_chime, R.string.tone_chime),
    CLASSIC("classic", R.raw.tone_classic, R.string.tone_classic),
    PULSE("pulse", R.raw.tone_pulse, R.string.tone_pulse),
    GENTLE("gentle", R.raw.tone_gentle, R.string.tone_gentle),
    ;

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id }
    }
}

@Singleton
class SoundCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
    private val assetDao: AudioAssetDao,
) {
    fun builtinUri(tone: BuiltinTone): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .path(tone.res.toString())
        .build()

    /** The guaranteed-offline fallback used whenever a chosen sound cannot be played. */
    val fallbackUri: Uri get() = builtinUri(BuiltinTone.PULSE)

    /** Resolves a key to a playable URI; null means "no sound". */
    suspend fun resolve(key: SoundKey): Uri? = when (key) {
        is SoundKey.Builtin -> builtinUri(BuiltinTone.byId(key.id) ?: BuiltinTone.PULSE)
        SoundKey.SystemAlarm -> RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: fallbackUri
        is SoundKey.Asset -> assetDao.get(key.id)?.uri?.let(Uri::parse) ?: fallbackUri
        SoundKey.None -> null
    }

    suspend fun label(key: SoundKey): String = when (key) {
        is SoundKey.Builtin -> context.getString((BuiltinTone.byId(key.id) ?: BuiltinTone.PULSE).label)
        SoundKey.SystemAlarm -> context.getString(R.string.sound_system_alarm)
        is SoundKey.Asset -> assetDao.get(key.id)?.displayName ?: context.getString(R.string.sound_missing)
        SoundKey.None -> context.getString(R.string.sound_none)
    }
}
