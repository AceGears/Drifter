package com.acegears.drifter.feature.musiceditor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.AudioEdit
import com.acegears.drifter.core.common.AudioMarker
import com.acegears.drifter.core.common.Markers
import com.acegears.drifter.core.designsystem.Spacing

/**
 * The markers of the sound being edited: put one at the playhead, step to the one before
 * or after it, and for each one go there, name it or remove it. A marker stays with the
 * sound it marks through cuts and pastes; every change here is an edit that Undo takes back.
 */
@Composable
internal fun MarkerTools(viewModel: AudioEditorViewModel, edit: AudioEdit, position: Long, refusal: String?) {
    var renaming by remember { mutableStateOf<AudioMarker?>(null) }

    ToolTitle("Markers")
    ToolRow {
        Tool("Add marker at playhead", true, viewModel::addMarker)
        Tool("Previous marker", Markers.before(edit.markers, position) != null, viewModel::previousMarker)
        Tool("Next marker", Markers.after(edit.markers, position) != null, viewModel::nextMarker)
    }
    if (refusal != null) {
        Text(
            text = refusal,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )
    }
    if (edit.markers.isEmpty()) {
        Text(
            text = "No markers yet. A marker names a place and stays with the sound it marks when you cut or paste before it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        for (marker in edit.markers) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "Move the playhead here") { viewModel.goToMarker(marker.frame) }
                    // One thing to a screen reader: the name and the place, then what a press does.
                    .semantics { contentDescription = Markers.spoken(marker, edit.sampleRate) }
                    .heightIn(min = 48.dp)
                    .padding(start = Spacing.lg, end = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(Markers.title(marker, edit.sampleRate), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (marker.label.isNotEmpty()) {
                        Text(
                            text = Markers.place(marker.frame, edit.sampleRate),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onClick = { renaming = marker }) { Text("Rename") }
                TextButton(onClick = { viewModel.removeMarker(marker.frame) }) { Text("Remove") }
            }
        }
    }

    renaming?.let { marker ->
        var name by rememberSaveable(marker.frame) { mutableStateOf(marker.label) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Name this marker") },
            text = {
                Column {
                    Text("At ${Markers.place(marker.frame, edit.sampleRate)}. Without a name it is called by its place.")
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(Markers.LABEL_MAX) },
                        label = { Text("Marker name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renaming = null
                        viewModel.renameMarker(marker.frame, name)
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
}
