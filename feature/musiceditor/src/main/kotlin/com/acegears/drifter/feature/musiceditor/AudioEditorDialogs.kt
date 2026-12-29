package com.acegears.drifter.feature.musiceditor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.acegears.drifter.core.common.AudioFormat
import com.acegears.drifter.core.common.ExportPlan
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import kotlin.math.roundToInt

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
    toMusicFolder: Boolean,
    onDismiss: () -> Unit,
    onExport: (String, AudioFormat, Int) -> Unit,
) {
    var name by remember { mutableStateOf(suggestedName) }
    var format by remember { mutableStateOf(AudioFormat.M4A) }
    var bitrate by remember { mutableIntStateOf(192) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export the edited sound") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text("File name") },
                    suffix = { Text(".${format.extension}") },
                    singleLine = true,
                )
                AudioFormat.entries.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(selected = option == format, role = Role.RadioButton) { format = option },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        RadioButton(selected = option == format, onClick = null)
                        Text(option.label)
                    }
                }
                if (format == AudioFormat.M4A) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        ExportPlan.AUDIO_BITRATES_KBPS.forEach { option ->
                            FilterChip(selected = option == bitrate, onClick = { bitrate = option }, label = { Text("$option kbit/s") })
                        }
                    }
                }
                val size = estimate(format, bitrate)
                Text(
                    text = "About ${VideoLabels.size(size)}. " +
                        if (toMusicFolder) "Saved as a new file in Music/Drifter." else "You will be asked where to save the new file.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onExport(name, format, bitrate) }, enabled = name.isNotBlank()) { Text("Export") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
