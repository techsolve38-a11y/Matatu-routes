package com.destinationalert.ui.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.destinationalert.audio.AlertDispatcher
import com.destinationalert.audio.AudioRecorder
import com.destinationalert.audio.BuiltinTone
import com.destinationalert.audio.SoundKey
import com.destinationalert.data.local.AudioAssetDao
import com.destinationalert.data.local.AudioAssetEntity
import com.destinationalert.data.local.AudioAssetKind
import com.destinationalert.data.repository.Clock
import com.destinationalert.data.settings.LevelAudio
import com.destinationalert.data.settings.SettingsRepository
import com.destinationalert.data.settings.UserPreferences
import com.destinationalert.data.settings.VoiceLanguage
import com.destinationalert.domain.model.AlertLevel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class AudioState(
    val prefs: UserPreferences = UserPreferences(),
    val assets: List<AudioAssetEntity> = emptyList(),
    val recording: Boolean = false,
    val message: Int? = null,
)

@HiltViewModel
class AudioSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val assetDao: AudioAssetDao,
    private val dispatcher: AlertDispatcher,
    private val recorder: AudioRecorder,
    private val clock: Clock,
) : ViewModel() {
    private val recording = MutableStateFlow(false)
    private val message = MutableStateFlow<Int?>(null)

    val state: StateFlow<AudioState> = combine(settings.preferences, assetDao.observeAll(), recording, message) { p, a, r, m ->
        AudioState(p, a, r, m)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AudioState())

    val builtinTones = BuiltinTone.entries

    fun update(level: AlertLevel, audio: LevelAudio) {
        viewModelScope.launch { settings.setLevelAudio(level, audio) }
    }

    fun setVoiceLanguage(lang: VoiceLanguage) {
        viewModelScope.launch { settings.setVoiceLanguage(lang) }
    }

    fun preview(level: AlertLevel) = dispatcher.preview(level, state.value.prefs.audioFor(level), state.value.prefs)
    fun stopPreview() = dispatcher.stop()

    /** Adds a music file chosen with the system picker; keeps read access across reboots. */
    fun addMusic(uri: Uri, assignTo: AlertLevel?) {
        viewModelScope.launch {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Log.w(TAG, "Could not persist access to $uri", e)
                message.value = com.destinationalert.R.string.audio_file_access_failed
                return@launch
            }
            val name = displayName(uri) ?: context.getString(com.destinationalert.R.string.audio_music_file)
            val id = assetDao.insert(AudioAssetEntity(uri = uri.toString(), displayName = name, kind = AudioAssetKind.MUSIC, addedAt = clock.now()))
            assignTo?.let { level -> update(level, state.value.prefs.audioFor(level).copy(soundKey = SoundKey.Asset(id).key)) }
        }
    }

    fun startRecording(): Boolean {
        val ok = recorder.start()
        recording.value = ok
        if (!ok) message.value = com.destinationalert.R.string.audio_record_failed
        return ok
    }

    fun stopRecording(assignTo: AlertLevel?) {
        val file = recorder.stop()
        recording.value = false
        if (file == null) {
            message.value = com.destinationalert.R.string.audio_record_too_short
            return
        }
        viewModelScope.launch {
            val count = state.value.assets.count { it.kind == AudioAssetKind.RECORDING } + 1
            val id = assetDao.insert(
                AudioAssetEntity(
                    uri = Uri.fromFile(file).toString(),
                    displayName = context.getString(com.destinationalert.R.string.audio_recording_n, count),
                    kind = AudioAssetKind.RECORDING,
                    addedAt = clock.now(),
                ),
            )
            assignTo?.let { level -> update(level, state.value.prefs.audioFor(level).copy(soundKey = SoundKey.Asset(id).key)) }
        }
    }

    fun deleteAsset(asset: AudioAssetEntity) {
        viewModelScope.launch {
            // Any level using this asset reverts to its default sound.
            AlertLevel.entries.forEach { level ->
                val audio = state.value.prefs.audioFor(level)
                if (audio.soundKey == SoundKey.Asset(asset.id).key) {
                    update(level, audio.copy(soundKey = UserPreferences.DEFAULT_LEVEL_AUDIO.getValue(level).soundKey))
                }
            }
            assetDao.delete(asset.id)
            val uri = Uri.parse(asset.uri)
            if (asset.kind == AudioAssetKind.RECORDING && uri.scheme == "file") uri.path?.let { File(it).delete() }
            if (asset.kind == AudioAssetKind.MUSIC) {
                try {
                    context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: SecurityException) {
                    Log.w(TAG, "Permission for $uri already released", e)
                }
            }
        }
    }

    fun consumeMessage() {
        message.value = null
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.') else null
        }

    override fun onCleared() {
        if (recorder.isRecording) recorder.stop()
        super.onCleared()
    }

    private companion object {
        const val TAG = "AudioSettings"
    }
}
