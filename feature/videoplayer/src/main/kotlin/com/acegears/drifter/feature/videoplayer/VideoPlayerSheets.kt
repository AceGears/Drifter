package com.acegears.drifter.feature.videoplayer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.common.SleepTimer
import com.acegears.drifter.core.common.SubtitleText
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.playback.VideoPlayerState
import kotlin.math.abs

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)

@Composable
internal fun PlayerSheetHost(sheet: PlayerSheet, viewModel: VideoPlayerViewModel, state: VideoPlayerState, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = Spacing.lg),
        ) {
            when (sheet) {
                PlayerSheet.SPEED -> SpeedSheet(state.speed) { speed ->
                    viewModel.setSpeed(speed)
                    onDismiss()
                }
                PlayerSheet.AUDIO -> AudioSheet(state) { option ->
                    viewModel.selectAudioTrack(option)
                    onDismiss()
                }
                PlayerSheet.SUBTITLES -> SubtitleSheet(viewModel, state)
                PlayerSheet.SLEEP -> SleepSheet(viewModel.sleepTimer.collectAsStateWithLifecycle().value != null) { minutes ->
                    viewModel.setSleepTimer(minutes)
                    onDismiss()
                }
                PlayerSheet.NONE -> Unit
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}

@Composable
private fun SheetNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
    )
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = Spacing.touchTarget)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** [running]: a timer is set. Choosing a length sets a new one from now; Off ends it. */
@Composable
private fun SleepSheet(running: Boolean, onPick: (Int?) -> Unit) {
    SheetTitle("Sleep timer")
    ChoiceRow(label = "Off", selected = !running, onSelect = { onPick(null) })
    SleepTimer.CHOICES_MINUTES.forEach { minutes ->
        // None is marked: a running timer is shown by what is left, not by the length it was set to.
        ChoiceRow(label = SleepTimer.choiceInWords(minutes), selected = false, onSelect = { onPick(minutes) })
    }
    SheetNote("The video is paused when the time is up. Closing the player ends the timer.")
}

@Composable
private fun SpeedSheet(current: Float, onPick: (Float) -> Unit) {
    SheetTitle("Playback speed")
    SPEEDS.forEach { speed ->
        ChoiceRow(
            label = if (speed == 1f) "1× (normal)" else speedLabel(speed),
            selected = abs(speed - current) < 0.01f,
            onSelect = { onPick(speed) },
        )
    }
    SheetNote("The pitch of voices and music stays the same at every speed.")
}

@Composable
private fun AudioSheet(state: VideoPlayerState, onPick: (com.acegears.drifter.media.playback.VideoTrackOption) -> Unit) {
    SheetTitle("Audio track")
    state.audioTracks.forEach { option ->
        ChoiceRow(label = option.label, selected = option.selected, onSelect = { onPick(option) })
    }
    if (state.audioUnsupported) SheetNote("This video's sound is in a format this device cannot play.")
}

@Composable
private fun SubtitleSheet(viewModel: VideoPlayerViewModel, state: VideoPlayerState) {
    val external by viewModel.externalSubtitles.collectAsStateWithLifecycle()
    val delayMs by viewModel.subtitleDelayMs.collectAsStateWithLifecycle()
    // Any document may be offered: subtitle files have no dependable type on Android.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.chooseSubtitles(uri)
    }
    val file = external
    val embeddedOn = file == null && state.subtitleTracks.any { it.selected }

    SheetTitle("Subtitles")
    ChoiceRow(label = "Off", selected = file == null && !embeddedOn) {
        viewModel.turnSubtitlesOff()
    }
    state.subtitleTracks.forEach { option ->
        ChoiceRow(label = option.label, selected = file == null && option.selected) {
            viewModel.selectEmbeddedSubtitles(option)
        }
    }
    if (file != null) {
        ChoiceRow(label = "File: ${file.name}", selected = true, onSelect = {})
    }
    Row(
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        FilledTonalButton(onClick = { picker.launch(arrayOf("*/*")) }) {
            Text(if (file == null) "Choose a subtitle file" else "Choose another file")
        }
        if (file != null) {
            OutlinedButton(onClick = viewModel::removeSubtitles) { Text("Forget this file") }
        }
    }
    if (file != null) {
        SheetTitle("Timing")
        Row(
            modifier = Modifier.padding(horizontal = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { viewModel.nudgeSubtitleDelay(-500) }) { Text("−0.5 s") }
            TextButton(onClick = { viewModel.nudgeSubtitleDelay(-100) }) { Text("−0.1 s") }
            Text(
                text = delayLabel(delayMs),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.nudgeSubtitleDelay(100) }) { Text("+0.1 s") }
            TextButton(onClick = { viewModel.nudgeSubtitleDelay(500) }) { Text("+0.5 s") }
        }
        if (delayMs != 0L) {
            TextButton(onClick = viewModel::resetSubtitleDelay, modifier = Modifier.padding(horizontal = Spacing.sm)) {
                Text("Reset timing")
            }
        }
        EncodingRow(current = file.charsetName, onPick = viewModel::setSubtitleCharset)
        SheetNote("Text size, colour and position are in Settings, under Video subtitles.")
    } else if (embeddedOn) {
        SheetNote("Subtitles stored inside the video cannot be re-timed. Picture subtitles (PGS, VobSub) are not shown.")
    } else {
        SheetNote("Drifter reads SRT, VTT, ASS, SSA and MicroDVD SUB files. The file is read on this phone and never sent anywhere.")
    }
}

@Composable
private fun EncodingRow(current: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = SubtitleText.CHARSETS.firstOrNull { it.second == current }?.first ?: "Automatic"
    Box(modifier = Modifier.padding(horizontal = Spacing.sm)) {
        TextButton(onClick = { open = true }) { Text("Text encoding: $label") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Automatic") },
                onClick = {
                    open = false
                    onPick(null)
                },
            )
            SubtitleText.CHARSETS.forEach { (name, charset) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        open = false
                        onPick(charset)
                    },
                )
            }
        }
    }
}

private fun delayLabel(delayMs: Long): String {
    if (delayMs == 0L) return "No delay"
    val tenths = abs(delayMs) / 100
    val amount = "${tenths / 10}.${tenths % 10} s"
    return if (delayMs > 0) "$amount later" else "$amount earlier"
}

/**
 * Draws the subtitles: the picked file's cues if there is one, otherwise the text of the
 * video's own subtitle track. Always in the user's chosen style, near the bottom of the screen.
 */
@Composable
internal fun SubtitleOverlay(viewModel: VideoPlayerViewModel, prefs: UserPreferences, compact: Boolean) {
    val external by viewModel.externalSubtitles.collectAsStateWithLifecycle()
    val embedded by viewModel.embeddedCues.collectAsStateWithLifecycle()
    val position by viewModel.positionMs.collectAsStateWithLifecycle()
    val delayMs by viewModel.subtitleDelayMs.collectAsStateWithLifecycle()
    val lines = external?.track?.activeAt(position, delayMs)?.map { it.text } ?: embedded
    if (lines.isEmpty()) return

    val color = when (prefs.subtitleColor) {
        "yellow" -> Color(0xFFFFEB3B)
        "cyan" -> Color(0xFF80DEEA)
        "green" -> Color(0xFF69F0AE)
        else -> Color.White
    }
    // Much smaller in the floating window, where the whole picture is a few centimetres wide.
    val size = (if (compact) 9f else 18f) * prefs.subtitleTextScale
    val style = TextStyle(fontSize = size.sp, lineHeight = (size * 1.3f).sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    val outlineWidth = with(LocalDensity.current) { (if (compact) 1.5f else 3f).dp.toPx() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val bottom = maxHeight * (prefs.subtitleBottomPercent / 100f)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = Spacing.lg, end = Spacing.lg, bottom = bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            lines.forEach { line ->
                Box(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = prefs.subtitleBackgroundPercent / 100f), RoundedCornerShape(4.dp))
                        .padding(horizontal = Spacing.sm, vertical = 2.dp),
                ) {
                    if (prefs.subtitleOutline) {
                        // The same text drawn as a thick dark stroke underneath gives the letters an edge.
                        Text(line, style = style.copy(color = Color.Black, drawStyle = Stroke(width = outlineWidth, join = StrokeJoin.Round)))
                    }
                    Text(line, style = style.copy(color = color))
                }
            }
        }
    }
}
