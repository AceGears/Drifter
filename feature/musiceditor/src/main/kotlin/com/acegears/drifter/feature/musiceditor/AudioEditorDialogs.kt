package com.acegears.drifter.feature.musiceditor

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.EditTone
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.SoundTagWriter
import com.acegears.drifter.core.common.SoundTags
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.dsp.EffectSettings
import com.acegears.drifter.media.dsp.EqBands
import com.acegears.drifter.media.dsp.EqPresets
import kotlin.math.roundToInt

/**
 * The equalizer of the whole finished sound: the player's ten bands, bass and treble, and a
 * level to make room for what was raised. Nothing is applied until Apply, which makes it
 * one step to undo.
 */
@Composable
internal fun ToneDialog(initial: EffectSettings, onDismiss: () -> Unit, onConfirm: (EffectSettings) -> Unit) {
    var tone by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Equalizer of the whole sound") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    EqPresets.builtIn.forEach { preset ->
                        FilterChip(
                            selected = tone.bandGainsDb == preset.gainsDb,
                            onClick = { tone = tone.copy(bandGainsDb = preset.gainsDb) },
                            label = { Text(preset.name) },
                        )
                    }
                }
                EditTone.BAND_NAMES.forEachIndexed { index, name ->
                    ToneSlider(name, "$name band", tone.bandGainsDb[index]) { value ->
                        tone = tone.copy(bandGainsDb = tone.bandGainsDb.toMutableList().also { it[index] = value })
                    }
                }
                ToneSlider("Bass", "Bass", tone.bassDb) { tone = tone.copy(bassDb = it) }
                ToneSlider("Treble", "Treble", tone.trebleDb) { tone = tone.copy(trebleDb = it) }
                ToneSlider("Level", "Level before the equalizer", tone.preampDb) { tone = tone.copy(preampDb = it) }
                Text(
                    "What is raised past full loudness is bent, not cut off. Turn Level down to keep it clean.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(tone) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One band: its name and what it is set to, then a slider in whole decibels. */
@Composable
private fun ToneSlider(name: String, spoken: String, value: Float, onChange: (Float) -> Unit) {
    Text("$name: ${EditTone.gain(value)}", style = MaterialTheme.typography.bodyMedium)
    Slider(
        value = value,
        onValueChange = { onChange(it.roundToInt().toFloat()) },
        valueRange = -EqBands.MAX_GAIN_DB..EqBands.MAX_GAIN_DB,
        modifier = Modifier.semantics {
            contentDescription = spoken
            stateDescription = EditTone.gain(value)
        },
    )
}

/** Asks for one number with a slider, such as a volume change in decibels. */
@Composable
internal fun AmountDialog(
    title: String,
    range: ClosedFloatingPointRange<Float>,
    initial: Float,
    label: (Float) -> String,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    var value by remember { mutableFloatStateOf(initial) }
    // Tenths, so the number shown is the number applied.
    val shown = (value * 10).roundToInt() / 10f
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(label(shown), style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = range,
                    modifier = Modifier.semantics {
                        contentDescription = title
                        stateDescription = label(shown)
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(shown) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun ExportDialog(
    suggestedName: String,
    estimate: (AudioFormat, Int) -> Long,
    refusal: (AudioFormat) -> String?,
    details: SoundTags,
    cover: CoverState,
    onChooseCover: () -> Unit,
    onRemoveCover: () -> Unit,
    toMusicFolder: Boolean,
    onDismiss: () -> Unit,
    onExport: (ExportChoice) -> Unit,
) {
    var name by remember { mutableStateOf(suggestedName) }
    var format by remember { mutableStateOf(AudioFormat.M4A) }
    var bitrate by remember { mutableIntStateOf(192) }
    var title by remember { mutableStateOf(details.title) }
    var artist by remember { mutableStateOf(details.artist) }
    var album by remember { mutableStateOf(details.album) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export the edited sound") },
        text = {
            // Taller than a small screen once the details are shown: it scrolls.
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text("File name") },
                    suffix = { Text(".${format.extension}") },
                    singleLine = true,
                )
                AudioFormat.entries.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(selected = option == format, role = Role.RadioButton) {
                            format = option
                            // A rate chosen for one type is brought to the nearest the other can be made at.
                            bitrate = ExportPlan.fitBitrate(option, bitrate)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        RadioButton(selected = option == format, onClick = null)
                        Text(option.label)
                    }
                }
                val rates = ExportPlan.audioBitrates(format)
                if (rates.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        rates.forEach { option ->
                            FilterChip(selected = option == bitrate, onClick = { bitrate = option }, label = { Text("$option kbit/s") })
                        }
                    }
                }
                // What the file says of itself to a player; every kind of file carries it.
                Text("Details written into the file (each may be left empty)", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = title, onValueChange = { title = it.take(SoundTagWriter.MAX_LENGTH) }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it.take(SoundTagWriter.MAX_LENGTH) }, label = { Text("Artist") }, singleLine = true)
                OutlinedTextField(value = album, onValueChange = { album = it.take(SoundTagWriter.MAX_LENGTH) }, label = { Text("Album") }, singleLine = true)
                // A picture for the file, kept with the project. It goes into every kind of file but WAV.
                Text("Cover picture", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    cover.picture?.let { picture ->
                        Image(
                            bitmap = picture,
                            contentDescription = "The cover picture",
                            modifier = Modifier.size(COVER_THUMB).clip(MaterialTheme.shapes.small),
                            contentScale = ContentScale.Fit,
                        )
                    }
                    TextButton(onClick = onChooseCover) { Text(if (cover.picture == null) "Choose a picture" else "Choose another") }
                    if (cover.picture != null) TextButton(onClick = onRemoveCover) { Text("Remove") }
                }
                Text(
                    text = cover.problem ?: when {
                        cover.picture == null -> "None. A picture you choose is only read: a small copy is kept with the project."
                        format == AudioFormat.WAV -> "A WAV file cannot carry a picture: this file will have none."
                        else -> "Goes into the file. Removing it here does not touch the picture it was made from."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (cover.problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val refused = refusal(format)
                if (refused != null) {
                    Text(text = refused, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else {
                    val size = estimate(format, bitrate)
                    Text(
                        text = "About ${VideoLabels.size(size)}. " +
                            if (toMusicFolder) "Saved as a new file in Music/Drifter." else "You will be asked where to save the new file.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Details are kept for the next export also when this file cannot carry them.
                    onExport(ExportChoice(name, format, bitrate, SoundTagWriter.tidy(SoundTags(title, artist, album))))
                },
                enabled = name.isNotBlank() && refusal(format) == null,
            ) { Text("Export") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The side of the cover's small picture in the export dialog: a touch target's. */
private val COVER_THUMB = 48.dp

/** What the export dialog was left with: the file's name and kind, its bit rate where it has one, and its details. */
internal data class ExportChoice(val name: String, val format: AudioFormat, val bitrateKbps: Int, val tags: SoundTags)
