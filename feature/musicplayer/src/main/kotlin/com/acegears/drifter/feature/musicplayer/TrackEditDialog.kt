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

/** What an album's files call it now (null when they cannot be read) and whether the user gave it another name. */
data class AlbumEditing(val fileTitle: String?, val renamed: Boolean)

/**
 * Gives a whole album another name in Drifter. It stays the same album, with its tracks and
 * its artwork; no file is written. [shown] is the name it is listed under now.
 */
@Composable
internal fun AlbumRenameDialog(albumId: Long, shown: String, viewModel: LibraryViewModel, onDismiss: () -> Unit) {
    // Null until the files' own album name has been read.
    val editing by produceState<AlbumEditing?>(null, albumId) { value = viewModel.albumEditing(albumId) }
    var name by remember(albumId) { mutableStateOf(shown) }
    val read = editing
    val fileTitle = read?.fileTitle

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename album") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Field("Album name", name) { name = it }
                Text(
                    text = when {
                        read == null -> "Reading what the files say…"
                        fileTitle == null -> "This album's files cannot be read from the phone's music library right now, so its name cannot be changed."
                        else -> "Kept in Drifter only: no file is changed. It stays one album, with its tracks and its artwork; " +
                            "only the name it is listed under changes. An empty field means as in the files."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (fileTitle != null && read?.renamed == true) {
                    Text(
                        text = if (fileTitle.isEmpty()) "Renamed in Drifter. Its files give it no name." else "Renamed in Drifter. Its files call it \"$fileTitle\".",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (fileTitle != null) viewModel.saveAlbumTitle(albumId, TrackEdits.albumTitle(fileTitle, name))
                    onDismiss()
                },
                enabled = fileTitle != null,
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (fileTitle != null && read?.renamed == true) {
                    TextButton(
                        onClick = {
                            viewModel.saveAlbumTitle(albumId, null)
                            onDismiss()
                        },
                    ) { Text("As in the files") }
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
