package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.acegears.drifter.core.common.TrackEdit
import com.acegears.drifter.core.common.TrackEdits
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.Track

/** What the edit screen works from: what the file says now (null when it cannot be read) and the edit kept so far. */
data class TrackEditing(val file: Track?, val edit: TrackEdit?)

/**
 * Changes how one track is shown in Drifter: title, artist, album artist, genre, year and
 * track number. Nothing is written into the file, and the screen says so. Saving keeps only
 * the fields that differ from the file; "As in the file" drops the edit.
 */
@Composable
internal fun TrackEditDialog(track: Track, viewModel: LibraryViewModel, onDismiss: () -> Unit) {
    // Null until the file's own details have been read.
    val editing by produceState<TrackEditing?>(null, track.id) { value = viewModel.editing(track.id) }
    var form by remember(track.id) { mutableStateOf(TrackEdits.form(track)) }
    val problem = TrackEdits.problem(form)
    val read = editing
    val file = read?.file

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit details") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Field("Title", form.title) { form = form.copy(title = it) }
                Field("Artist", form.artist) { form = form.copy(artist = it) }
                Field("Album artist", form.albumArtist) { form = form.copy(albumArtist = it) }
                Field("Genre", form.genre) { form = form.copy(genre = it) }
                Field("Year", form.year, digits = true) { form = form.copy(year = it) }
                Field("Track number", form.trackNumber, digits = true) { form = form.copy(trackNumber = it) }
                if (problem != null) {
                    Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Text(
                    text = when {
                        read == null -> "Reading what the file says…"
                        file == null -> "This file cannot be read from the phone's music library right now, so its details cannot be changed."
                        else -> "Kept in Drifter only: the file is not changed, and other apps go on showing what it says. " +
                            "An empty field means as in the file. The album's name cannot be changed here."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val edited = TrackEdits.inWords(read?.edit)
                if (edited.isNotEmpty()) Text(edited, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (file != null) viewModel.saveTrackEdit(track.id, TrackEdits.fromForm(file, form))
                    onDismiss()
                },
                enabled = file != null && problem == null,
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (file != null && read?.edit != null) {
                    TextButton(
                        onClick = {
                            viewModel.saveTrackEdit(track.id, TrackEdit())
                            onDismiss()
                        },
                    ) { Text("As in the file") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun Field(label: String, value: String, digits: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(TrackEdits.MAX_TEXT)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = if (digits) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth(),
    )
}
