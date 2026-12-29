package com.acegears.drifter.feature.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.SpeechSettings
import com.acegears.drifter.core.common.SpeechVoices
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.capture.SpeechMaker
import com.acegears.drifter.media.capture.SpeechState
import com.acegears.drifter.media.capture.SpeechStatus
import com.acegears.drifter.media.export.RecordingSaver
import com.acegears.drifter.media.export.SavedRecording
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class TextToSpeechViewModel @Inject constructor(
    private val maker: SpeechMaker,
    private val saver: RecordingSaver,
) : ViewModel() {
    val state: StateFlow<SpeechState> = maker.state
    private var making: Job? = null

    fun open() = maker.open()

    /** Leaving the screen stops speech, abandons a file being made and lets the engine go. */
    fun close() {
        making?.cancel()
        making = null
        maker.close()
    }

    fun speak(text: String, voiceId: String?, settings: SpeechSettings) = maker.speak(text, voiceId, settings)

    fun stopSpeaking() = maker.stopSpeaking()

    fun make(text: String, voiceId: String?, settings: SpeechSettings, asM4a: Boolean) {
        if (making?.isActive == true) return
        making = viewModelScope.launch { maker.make(text, voiceId, settings, saver.stampedName("Speech"), asM4a) }
    }

    fun cancelMaking() {
        making?.cancel()
        making = null
    }

    override fun onCleared() {
        maker.close()
    }
}

/** The most text accepted at once; about three hours of speech. */
private const val MAX_TEXT = 100_000

/**
 * Text-to-speech: type or paste text, choose a voice of the phone's speech engine, listen,
 * and save the speech as a sound file. [onEdit] opens the saved sound in the Music Editor.
 */
@Composable
fun TextToSpeechScreen(onClose: () -> Unit, onEdit: (SavedRecording) -> Unit, modifier: Modifier = Modifier) {
    val viewModel: TextToSpeechViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var voiceId by rememberSaveable { mutableStateOf<String?>(null) }
    var rate by rememberSaveable { mutableFloatStateOf(1f) }
    var pitch by rememberSaveable { mutableFloatStateOf(1f) }
    var volume by rememberSaveable { mutableFloatStateOf(1f) }
    var pauseSeconds by rememberSaveable { mutableFloatStateOf(0.6f) }
    var asM4a by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(Unit) {
        viewModel.open()
        onDispose { viewModel.close() }
    }

    val settings = SpeechSettings(rate, pitch, volume, (pauseSeconds * 1000).toLong())
    val voice = remember(state.offer, voiceId, state.engineDefaultVoice) {
        SpeechVoices.pick(state.offer, voiceId, state.engineDefaultVoice, Locale.getDefault().toLanguageTag())
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Text-to-speech") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onClose) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            when {
                state.status == SpeechStatus.STARTING -> MessagePanel(
                    icon = DrifterIcons.Lyrics,
                    title = "Connecting…",
                    body = "Looking for the phone's speech engine and its voices.",
                )
                state.status == SpeechStatus.UNAVAILABLE -> MessagePanel(
                    icon = DrifterIcons.Lyrics,
                    title = "No speech engine",
                    body = "This phone has no text-to-speech engine switched on. Drifter has no voices of its own: install or " +
                        "enable an engine in Android's settings (Accessibility, Text-to-speech output), then come back.",
                )
                voice == null -> MessagePanel(
                    icon = DrifterIcons.Lyrics,
                    title = "No voices on this phone",
                    body = "The speech engine${engineName(state)} offers no voice that works on the phone itself. " +
                        leftOut(state).ifEmpty { "Add a voice in the engine's settings, then come back." },
                )
                else -> Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(MAX_TEXT) },
                        label = { Text("Text to speak") },
                        supportingText = { Text("${text.length} characters. An empty line starts a new paragraph.") },
                        enabled = !state.making,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 320.dp),
                    )

                    OptionTitle("Voice")
                    LanguageChoice(
                        languages = state.offer.languages,
                        selected = voice.language,
                        enabled = !state.making,
                        onSelect = { language -> voiceId = state.offer.voices.firstOrNull { it.language == language }?.id },
                    )
                    val inLanguage = state.offer.voices.filter { it.language == voice.language }
                    if (inLanguage.size > 1) {
                        ChipChoice(options = inLanguage, selected = voice, label = { it.label }, onSelect = { voiceId = it.id }, enabled = !state.making)
                    }
                    Text(
                        "Voices come from the phone's speech engine${engineName(state)}, not from Drifter, and are made on the phone. " + leftOut(state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    LabelledSlider("Speed", multiple(rate), rate, SpeechSettings.MIN_RATE..SpeechSettings.MAX_RATE, { rate = it }, !state.making)
                    LabelledSlider("Pitch", multiple(pitch), pitch, SpeechSettings.MIN_PITCH..SpeechSettings.MAX_PITCH, { pitch = it }, !state.making)
                    LabelledSlider("Loudness", "${(volume * 100).roundToInt()} %", volume, 0f..1f, { volume = it }, !state.making)
                    LabelledSlider(
                        "Pause between paragraphs",
                        String.format(Locale.ROOT, "%.1f s", pauseSeconds),
                        pauseSeconds,
                        0f..3f,
                        { pauseSeconds = it },
                        !state.making,
                    )

                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

                    if (state.making) {
                        LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Making the sound file" },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            Text("Making the sound file… ${state.progress} %", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = viewModel::cancelMaking) { Text("Cancel") }
                        }
                    } else {
                        OptionTitle("Save as")
                        ChipChoice(
                            options = listOf(false, true),
                            selected = asM4a,
                            label = { if (it) "M4A (small)" else "WAV (exact)" },
                            onSelect = { asM4a = it },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            if (state.speaking) {
                                FilledTonalButton(onClick = viewModel::stopSpeaking) { Text("Stop") }
                            } else {
                                FilledTonalButton(onClick = { viewModel.speak(text, voice.id, settings) }, enabled = text.isNotBlank()) { Text("Listen") }
                            }
                            Button(onClick = { viewModel.make(text, voice.id, settings, asM4a) }, enabled = text.isNotBlank()) { Text("Save as a sound file") }
                        }
                    }

                    val saved = state.saved
                    if (saved != null && !state.making) {
                        SavedPanel(saved, listOf("Edit this sound" to { onEdit(saved) }))
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageChoice(languages: List<String>, selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(onClick = { open = true }, label = { Text("Language: $selected") }, enabled = enabled && languages.size > 1)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            languages.forEach { language ->
                DropdownMenuItem(
                    text = { Text(if (language == selected) "$language (chosen)" else language) },
                    onClick = {
                        open = false
                        onSelect(language)
                    },
                )
            }
        }
    }
}

private fun multiple(value: Float): String = String.format(Locale.ROOT, "%.2f×", value)

private fun engineName(state: SpeechState): String = if (state.engineLabel.isBlank()) "" else " (${state.engineLabel})"

/** Says which of the engine's voices are not offered, and why. */
private fun leftOut(state: SpeechState): String {
    val parts = ArrayList<String>()
    val online = state.offer.onlineLeftOut
    if (online > 0) {
        parts += (if (online == 1) "One online voice is" else "$online online voices are") +
            " not offered, because the engine would send your text over the internet to make them."
    }
    val missing = state.offer.notInstalledLeftOut
    if (missing > 0) {
        parts += (if (missing == 1) "One voice is" else "$missing voices are") +
            " not downloaded yet; add them in the engine's settings to use them here."
    }
    return parts.joinToString(" ")
}
