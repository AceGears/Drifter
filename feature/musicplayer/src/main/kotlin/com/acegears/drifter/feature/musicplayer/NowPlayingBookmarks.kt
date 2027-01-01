package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.common.Bookmark
import com.acegears.drifter.core.common.Bookmarks
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.NameAndActions
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.playback.PlaybackUiState

/**
 * The bookmarks of the track that plays: keep the place the player is at, go to one that
 * was kept, give one another name, remove one. They are the listener's own notes in Drifter; the file is not
 * changed.
 */
@Composable
internal fun BookmarksSheet(state: PlaybackUiState, playback: PlaybackViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val bookmarks by playback.bookmarks.collectAsStateWithLifecycle()
    val refusal by playback.bookmarkRefusal.collectAsStateWithLifecycle()
    val positionMs by playback.positionMs.collectAsStateWithLifecycle()
    var label by rememberSaveable(state.trackId) { mutableStateOf("") }
    var removing by remember { mutableStateOf<Bookmark?>(null) }
    var renaming by remember { mutableStateOf<Bookmark?>(null) }
    // A reason shown for one press is not there when the sheet is opened again.
    DisposableEffect(Unit) { onDispose { playback.forgetBookmarkRefusal() } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl)) {
            Text("Bookmarks", style = MaterialTheme.typography.titleMedium)
            Text(
                text = state.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(Bookmarks.LABEL_MAX) },
                label = { Text("Name (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
            )
            Button(
                onClick = {
                    playback.addBookmark(label)
                    label = ""
                },
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
            ) { Text("Bookmark this place, ${TimeFormat.duration(positionMs)}") }
            refusal?.let { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }
            if (bookmarks.isEmpty()) {
                Text(
                    text = "No place in this track is kept yet. A bookmark is kept in Drifter; the music file is not changed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = Spacing.lg),
                )
            }
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm, bottom = Spacing.lg)) {
            items(bookmarks, key = { it.id }, contentType = { "bookmark" }) { bookmark ->
                // The buttons go under the name where they would leave it too little room (a
                // large font, a narrow screen): beside it, "At 0:00" was a strip two letters wide.
                NameAndActions(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = "Go to this place") {
                            playback.goToBookmark(bookmark)
                            onDismiss()
                        }
                        // One thing to a screen reader: the name and the place, then what a press does.
                        .semantics { contentDescription = Bookmarks.spoken(bookmark) }
                        .heightIn(min = 56.dp)
                        .padding(start = Spacing.xl, end = Spacing.md),
                    name = {
                        Column {
                            Text(Bookmarks.title(bookmark), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (bookmark.label.isNotEmpty()) {
                                Text(
                                    text = TimeFormat.duration(bookmark.positionMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    actions = {
                        Row {
                            TextButton(onClick = { renaming = bookmark }) { Text("Rename") }
                            TextButton(onClick = { removing = bookmark }) { Text("Remove") }
                        }
                    },
                )
            }
        }
    }

    renaming?.let { bookmark ->
        var name by rememberSaveable(bookmark.id) { mutableStateOf(bookmark.label) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Name this bookmark") },
            text = {
                Column {
                    Text("At ${TimeFormat.duration(bookmark.positionMs)}. Without a name it is called by its place.")
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(Bookmarks.LABEL_MAX) },
                        label = { Text("Bookmark name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renaming = null
                        playback.renameBookmark(bookmark.id, name)
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    removing?.let { bookmark ->
        ConfirmDialog(
            title = "Remove this bookmark?",
            body = "${Bookmarks.spoken(bookmark)}. Only the bookmark is removed; the track is not changed.",
            confirmLabel = "Remove",
            onConfirm = {
                removing = null
                playback.removeBookmark(bookmark.id)
            },
            onDismiss = { removing = null },
        )
    }
}
