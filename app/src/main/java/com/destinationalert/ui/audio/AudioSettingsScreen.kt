package com.destinationalert.ui.audio

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.destinationalert.R
import com.destinationalert.audio.SoundKey
import com.destinationalert.data.local.AudioAssetEntity
import com.destinationalert.data.local.AudioAssetKind
import com.destinationalert.data.settings.LevelAudio
import com.destinationalert.data.settings.VoiceLanguage
import com.destinationalert.domain.model.AlertLevel
import com.destinationalert.ui.components.AppTopBar
import com.destinationalert.ui.components.EmptyState
import com.destinationalert.ui.components.ListRow
import com.destinationalert.ui.components.SecondaryButton
import com.destinationalert.ui.components.SectionHeader
import com.destinationalert.ui.components.levelTitle
import kotlin.math.roundToInt

private val REPEAT_OPTIONS = listOf(1, 2, 3, 5, 0)

@Composable
fun AudioSettingsScreen(onBack: () -> Unit, viewModel: AudioSettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pickerFor by remember { mutableStateOf<AlertLevel?>(null) }
    var assignNewTo by remember { mutableStateOf<AlertLevel?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.consumeMessage()
        }
    }

    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.addMusic(uri, assignNewTo)
        assignNewTo = null
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.startRecording()
    }

    fun toggleRecording() {
        if (state.recording) {
            viewModel.stopRecording(assignNewTo)
            assignNewTo = null
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            viewModel.startRecording()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(topBar = { AppTopBar(stringResource(R.string.audio_title), onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.audio_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            AlertLevel.entries.forEach { level ->
                LevelAudioCard(
                    level = level,
                    audio = state.prefs.audioFor(level),
                    soundLabel = soundLabel(state.prefs.audioFor(level).soundKey, state.assets),
                    onChange = { viewModel.update(level, it) },
                    onPickSound = { pickerFor = level },
                    onPreview = { viewModel.preview(level) },
                    onStop = viewModel::stopPreview,
                )
            }

            SectionHeader(stringResource(R.string.audio_voice_language))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = state.prefs.voiceLanguage == lang,
                        onClick = { viewModel.setVoiceLanguage(lang) },
                        label = { Text(stringResource(if (lang == VoiceLanguage.ENGLISH) R.string.lang_english else R.string.lang_swahili)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            Text(stringResource(R.string.audio_voice_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            SectionHeader(stringResource(R.string.audio_library))
            SecondaryButton(stringResource(R.string.audio_add_music), { musicPicker.launch(arrayOf("audio/*")) }, icon = Icons.Default.LibraryMusic)
            SecondaryButton(
                stringResource(if (state.recording) R.string.audio_stop_recording else R.string.audio_record),
                ::toggleRecording,
                Modifier.padding(top = 8.dp),
                icon = if (state.recording) Icons.Default.Stop else Icons.Default.Mic,
            )
            if (state.assets.isEmpty()) EmptyState(stringResource(R.string.audio_library_empty))
            state.assets.forEach { asset ->
                ListRow(
                    title = asset.displayName,
                    subtitle = stringResource(if (asset.kind == AudioAssetKind.MUSIC) R.string.audio_music_file else R.string.audio_recording),
                    icon = if (asset.kind == AudioAssetKind.MUSIC) Icons.Default.MusicNote else Icons.Default.RecordVoiceOver,
                    trailing = {
                        IconButton(onClick = { viewModel.deleteAsset(asset) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    },
                )
            }
            Text(stringResource(R.string.audio_copyright_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp))
        }
    }

    pickerFor?.let { level ->
        SoundPickerDialog(
            current = state.prefs.audioFor(level).soundKey,
            assets = state.assets,
            builtinLabels = viewModel.builtinTones.map { SoundKey.Builtin(it.id).key to stringResource(it.label) },
            onSelect = { key ->
                viewModel.update(level, state.prefs.audioFor(level).copy(soundKey = key))
                pickerFor = null
            },
            onAddMusic = {
                assignNewTo = level
                pickerFor = null
                musicPicker.launch(arrayOf("audio/*"))
            },
            onDismiss = { pickerFor = null },
        )
    }
}

@Composable
private fun soundLabel(key: String, assets: List<AudioAssetEntity>): String = when (val k = SoundKey.parse(key)) {
    is SoundKey.Builtin -> stringResource(com.destinationalert.audio.BuiltinTone.byId(k.id)?.label ?: R.string.tone_pulse)
    SoundKey.SystemAlarm -> stringResource(R.string.sound_system_alarm)
    is SoundKey.Asset -> assets.firstOrNull { it.id == k.id }?.displayName ?: stringResource(R.string.sound_missing)
    SoundKey.None -> stringResource(R.string.sound_none)
}

@Composable
private fun LevelAudioCard(
    level: AlertLevel,
    audio: LevelAudio,
    soundLabel: String,
    onChange: (LevelAudio) -> Unit,
    onPickSound: () -> Unit,
    onPreview: () -> Unit,
    onStop: () -> Unit,
) {
    var volume by remember(audio.volume) { mutableFloatStateOf(audio.volume) }
    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            Text(levelTitle(level), style = MaterialTheme.typography.titleMedium)
            ListRow(stringResource(R.string.audio_sound), soundLabel, Icons.Default.MusicNote, onClick = onPickSound)
            Text(stringResource(R.string.audio_volume, (volume * 100).roundToInt()), style = MaterialTheme.typography.bodyMedium)
            Slider(value = volume, onValueChange = { volume = it }, onValueChangeFinished = { onChange(audio.copy(volume = volume)) }, valueRange = 0.1f..1f)
            Text(stringResource(R.string.audio_repeat), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                REPEAT_OPTIONS.forEach { n ->
                    FilterChip(
                        selected = audio.repeatCount == n,
                        onClick = { onChange(audio.copy(repeatCount = n)) },
                        label = { Text(if (n == 0) stringResource(R.string.audio_until_stopped) else "×$n") },
                    )
                }
            }
            SwitchRow(stringResource(R.string.audio_vibrate), audio.vibrate) { onChange(audio.copy(vibrate = it)) }
            SwitchRow(stringResource(R.string.audio_speak), audio.speak) { onChange(audio.copy(speak = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPreview, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.audio_preview))
                }
                OutlinedButton(onClick = onStop, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Text(stringResource(R.string.audio_stop))
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SoundPickerDialog(
    current: String,
    assets: List<AudioAssetEntity>,
    builtinLabels: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    onAddMusic: () -> Unit,
    onDismiss: () -> Unit,
) {
    val options = buildList {
        addAll(builtinLabels)
        add(SoundKey.SystemAlarm.key to stringResource(R.string.sound_system_alarm))
        assets.forEach { add(SoundKey.Asset(it.id).key to it.displayName) }
        add(SoundKey.None.key to stringResource(R.string.sound_none))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.audio_choose_sound)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (key, label) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = key == current, onClick = { onSelect(key) }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = key == current, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                TextButton(onClick = onAddMusic) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null)
                    Text(stringResource(R.string.audio_add_music), modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
