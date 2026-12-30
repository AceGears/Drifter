package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.CollectionKind
import com.acegears.drifter.core.model.CollectionRef
import com.acegears.drifter.core.model.Track

/** The tracks of one album, artist, genre, folder or playlist. */
@Composable
internal fun CollectionScreen(
    ref: CollectionRef,
    viewModel: LibraryViewModel,
    currentTrackId: Long,
    actions: TrackActions,
    onBack: () -> Unit,
) {
    val tracksFlow = remember(ref) { viewModel.collectionTracks(ref) }
    val tracks by tracksFlow.collectAsStateWithLifecycle(initialValue = null)
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val isPlaylist = ref.kind == CollectionKind.PLAYLIST
    val rowActions = remember(actions, ref) {
        if (!isPlaylist) {
            actions
        } else {
            val playlistId = ref.key.toLongOrNull() ?: -1L
            TrackActions(
                onPlayNext = actions.onPlayNext,
                onAddToQueue = actions.onAddToQueue,
                onAddToPlaylist = actions.onAddToPlaylist,
                onToggleFavorite = actions.onToggleFavorite,
                onHide = actions.onHide,
                onShowDetails = actions.onShowDetails,
                onEdit = actions.onEdit,
                onRemoveFromPlaylist = { track: Track -> viewModel.removeFromPlaylist(playlistId, track.id) },
            )
        }
    }

    // An album is shown under the name its tracks carry now, which follows a rename; the name it
    // was opened under is only the first thing to show.
    val albumId = if (ref.kind == CollectionKind.ALBUM) ref.key.toLongOrNull() else null
    val albumName = tracks?.firstOrNull()?.album
    val title = if (albumId != null && albumName != null) unknownIfEmpty(albumName, "album") else ref.title
    var renaming by remember(ref) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            actions = {
                if (albumId != null && albumName != null) {
                    DrifterIconButton(DrifterIcons.Edit, "Rename this album", onClick = { renaming = true })
                }
            },
        )
        TrackList(
            tracks = tracks,
            favoriteIds = favoriteIds,
            currentTrackId = currentTrackId,
            actions = rowActions,
            onPlay = viewModel::play,
            onShuffle = viewModel::shuffle,
            emptyIcon = if (isPlaylist) DrifterIcons.Playlist else DrifterIcons.Track,
            emptyTitle = if (isPlaylist) "This playlist is empty" else "Nothing here",
            emptyBody = if (isPlaylist) {
                "Add tracks from any track's menu."
            } else {
                "These tracks are no longer in your library."
            },
            uniqueTracks = !isPlaylist,
            modifier = Modifier.weight(1f),
        )
    }
    if (renaming && albumId != null && albumName != null) {
        AlbumRenameDialog(albumId = albumId, shown = albumName, viewModel = viewModel, onDismiss = { renaming = false })
    }
}

@Composable
internal fun SearchScreen(
    viewModel: LibraryViewModel,
    currentTrackId: Long,
    actions: TrackActions,
    onBack: () -> Unit,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val history by viewModel.searchHistory.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            title = {
                TextField(
                    value = query,
                    onValueChange = viewModel::onQueryChange,
                    placeholder = { Text("Title, artist, album or file name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            viewModel.commitSearch()
                            keyboard?.hide()
                        },
                    ),
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            DrifterIconButton(DrifterIcons.Close, "Clear search", onClick = { viewModel.onQueryChange("") })
                        }
                    },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            },
        )
        Box(modifier = Modifier.weight(1f)) {
            when {
                query.isBlank() -> SearchHistory(
                    history = history,
                    onPick = viewModel::onQueryChange,
                    onClear = viewModel::clearSearchHistory,
                )
                else -> TrackList(
                    tracks = results,
                    favoriteIds = favoriteIds,
                    currentTrackId = currentTrackId,
                    actions = actions,
                    onPlay = { tracks, index ->
                        viewModel.commitSearch()
                        viewModel.play(tracks, index)
                    },
                    onShuffle = viewModel::shuffle,
                    emptyIcon = DrifterIcons.Search,
                    emptyTitle = "No matches",
                    emptyBody = "Nothing in your library matches \"${query.trim()}\".",
                )
            }
        }
    }
}

@Composable
private fun SearchHistory(history: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    if (history.isEmpty()) {
        MessagePanel(
            icon = DrifterIcons.Search,
            title = "Search your music",
            body = "Results appear as you type.",
        )
        return
    }
    Column(modifier = Modifier.padding(vertical = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Recent searches",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClear) { Text("Clear") }
        }
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(history, key = { it }) { term ->
                AssistChip(onClick = { onPick(term) }, label = { Text(term, maxLines = 1) })
            }
        }
    }
}
