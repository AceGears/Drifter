package com.acegears.drifter.feature.musiceditor

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.export.RecorderSettings
import com.acegears.drifter.media.export.RecorderState
import com.acegears.drifter.media.export.RecorderStatus
import com.acegears.drifter.media.export.SavedRecording
import com.acegears.drifter.media.export.VoiceRecorder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class RecorderViewModel @Inject constructor(private val recorder: VoiceRecorder) : ViewModel() {
    val state: StateFlow<RecorderState> = recorder.state
    val noiseSuppressionAvailable: Boolean get() = recorder.noiseSuppressionAvailable

    fun hasPermission(): Boolean = recorder.hasPermission()
    fun start(settings: RecorderSettings) = recorder.start(settings)
    fun pause() = recorder.pause()
    fun resume() = recorder.resume()
    fun clearResult() = recorder.clearResult()

    fun stop() {
        viewModelScope.launch { recorder.stop() }
    }

    fun discard() {
        viewModelScope.launch { recorder.discard() }
    }
}

private val SAMPLE_RATES = listOf(16_000 to "16 kHz (speech)", 44_100 to "44.1 kHz", 48_000 to "48 kHz")

/**
 * The voice recorder. Recording goes on if Drifter is left, with a notification saying so,
 * and ends only when Stop is pressed here. [onEdit] opens a finished recording in the editor.
 */
@Composable
fun RecorderScreen(onClose: () -> Unit, onEdit: (SavedRecording) -> Unit, modifier: Modifier = Modifier) {
    val viewModel: RecorderViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var sampleRate by rememberSaveable { mutableIntStateOf(44_100) }
    var stereo by rememberSaveable { mutableStateOf(false) }
    var asM4a by rememberSaveable { mutableStateOf(false) }
    var noiseSuppression by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val settings = RecorderSettings(sampleRate, stereo, asM4a, noiseSuppression = noiseSuppression)
    // Asked for when Record is pressed, not before.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) viewModel.start(settings)
    }
    val active = state.status == RecorderStatus.RECORDING || state.status == RecorderStatus.PAUSED

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Voice recorder") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onClose) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(TimeFormat.duration(state.elapsedMs), style = MaterialTheme.typography.displayMedium)
                Text(
                    text = when (state.status) {
                        RecorderStatus.RECORDING -> "Recording"
                        RecorderStatus.PAUSED -> "Paused"
                        RecorderStatus.SAVING -> "Saving"
                        RecorderStatus.IDLE -> "Ready"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state.status == RecorderStatus.RECORDING) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LevelHistory(state.history, Modifier.fillMaxWidth().height(96.dp))
                LinearProgressIndicator(
                    progress = { state.level },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Microphone level" },
                )
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                if (state.fellBackToMono) {
                    Text("This microphone records in mono only; the recording is mono.", style = MaterialTheme.typography.bodySmall)
                }
                if (denied) {
                    Text(
                        "Drifter cannot record without the microphone permission. If the system no longer asks, allow it for Drifter in system settings.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    when (state.status) {
                        RecorderStatus.IDLE -> Button(
                            onClick = {
                                viewModel.clearResult()
                                if (viewModel.hasPermission()) viewModel.start(settings) else permission.launch(Manifest.permission.RECORD_AUDIO)
                            },
                        ) { Text("Record") }
                        RecorderStatus.RECORDING -> {
                            FilledTonalButton(onClick = viewModel::pause) { Text("Pause") }
                            Button(onClick = viewModel::stop) { Text("Stop and save") }
                        }
                        RecorderStatus.PAUSED -> {
                            FilledTonalButton(onClick = viewModel::resume) { Text("Resume") }
                            Button(onClick = viewModel::stop) { Text("Stop and save") }
                            OutlinedButton(onClick = viewModel::discard) { Text("Discard") }
                        }
                        RecorderStatus.SAVING -> Text("Saving the recording…")
                    }
                }

                val saved = state.saved
                if (saved != null && !active) {
                    Text(
                        "Saved as ${saved.name} in ${saved.location} (${TimeFormat.duration(saved.durationMs)}).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FilledTonalButton(onClick = { onEdit(saved) }) { Text("Edit this recording") }
                }

                if (!active && state.status != RecorderStatus.SAVING) {
                    Options(
                        sampleRate = sampleRate,
                        stereo = stereo,
                        asM4a = asM4a,
                        noiseSuppression = noiseSuppression,
                        noiseSuppressionAvailable = viewModel.noiseSuppressionAvailable,
                        onSampleRate = { sampleRate = it },
                        onStereo = { stereo = it },
                        onM4a = { asM4a = it },
                        onNoiseSuppression = { noiseSuppression = it },
                    )
                }
            }
        }
    }
}

/** The last few seconds of loudness as bars, newest on the right. */
@Composable
private fun LevelHistory(history: List<Float>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier) {
        val middle = size.height / 2
        drawLine(line, Offset(0f, middle), Offset(size.width, middle), strokeWidth = 1f)
        val step = size.width / 120f
        history.forEachIndexed { index, level ->
            val x = size.width - (history.size - index - 0.5f) * step
            val half = (level * middle).coerceAtLeast(1f)
            drawLine(color, Offset(x, middle - half), Offset(x, middle + half), strokeWidth = step * 0.7f)
        }
    }
}

@Composable
private fun Options(
    sampleRate: Int,
    stereo: Boolean,
    asM4a: Boolean,
    noiseSuppression: Boolean,
    noiseSuppressionAvailable: Boolean,
    onSampleRate: (Int) -> Unit,
    onStereo: (Boolean) -> Unit,
    onM4a: (Boolean) -> Unit,
    onNoiseSuppression: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text("Quality", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            SAMPLE_RATES.forEach { (rate, label) ->
                FilterChip(selected = rate == sampleRate, onClick = { onSampleRate(rate) }, label = { Text(label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilterChip(selected = !stereo, onClick = { onStereo(false) }, label = { Text("Mono") })
            FilterChip(selected = stereo, onClick = { onStereo(true) }, label = { Text("Stereo") })
        }
        Text("Save as", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilterChip(selected = !asM4a, onClick = { onM4a(false) }, label = { Text("WAV (exact)") })
            FilterChip(selected = asM4a, onClick = { onM4a(true) }, label = { Text("M4A (small)") })
        }
        if (noiseSuppressionAvailable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = noiseSuppression, role = Role.Switch, onValueChange = onNoiseSuppression)
                    .heightIn(min = Spacing.touchTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Reduce background noise", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = noiseSuppression, onCheckedChange = null)
            }
        } else {
            Text("This phone offers no noise reduction for recording.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
