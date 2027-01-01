package com.acegears.drifter.feature.musicplayer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.LrcParser
import com.acegears.drifter.core.common.Lyrics
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.library.LyricsRepository
import com.acegears.drifter.media.library.LyricsSource
import com.acegears.drifter.media.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lyrics of the current track, parsed and ready to show. */
data class LyricsUi(
    val trackId: Long = -1,
    val trackTitle: String = "",
    val loaded: Boolean = false,
    val rawText: String = "",
    val lyrics: Lyrics = Lyrics.EMPTY,
    val source: LyricsSource? = null,
    val userOffsetMs: Long = 0,
) {
    val hasLyrics: Boolean get() = lyrics.lines.isNotEmpty()
}

@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val repository: LyricsRepository,
    private val player: PlayerConnection,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    val positionMs: StateFlow<Long> = player.positionMs

    val ui: StateFlow<LyricsUi> = player.state
        .map { it.trackId to it.title }
        .distinctUntilChanged()
        .flatMapLatest { (trackId, title) ->
            if (trackId < 0) {
                flowOf(LyricsUi(loaded = true))
            } else {
                repository.observe(trackId).map { stored ->
                    LyricsUi(
                        trackId = trackId,
                        trackTitle = title,
                        loaded = true,
                        rawText = stored?.text.orEmpty(),
                        lyrics = stored?.let { LrcParser.parse(it.text) } ?: Lyrics.EMPTY,
                        source = stored?.source,
                        userOffsetMs = stored?.offsetMs ?: 0,
                    )
                }
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUi())

    val textScale: StateFlow<Float> = preferences.preferences
        .map { it.lyricsTextScale }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun seekToLine(timeMs: Long) {
        val current = ui.value
        // Inverse of Lyrics.activeIndex: the position at which this line becomes active.
        player.seekTo((timeMs - current.lyrics.offsetMs - current.userOffsetMs).coerceAtLeast(0))
    }

    fun nudgeOffset(deltaMs: Long) {
        val current = ui.value
        if (current.trackId < 0) return
        viewModelScope.launch { repository.setOffset(current.trackId, current.userOffsetMs + deltaMs) }
    }

    fun save(text: String) {
        val trackId = ui.value.trackId
        viewModelScope.launch { repository.saveEdited(trackId, text) }
    }

    fun remove() {
        val trackId = ui.value.trackId
        viewModelScope.launch { repository.delete(trackId) }
    }

    fun import(document: Uri) {
        val trackId = ui.value.trackId
        if (trackId < 0) return
        viewModelScope.launch {
            try {
                repository.importFrom(trackId, document)
            } catch (error: IOException) {
                _messages.tryEmit("Could not import lyrics: ${error.message ?: "file unreadable"}")
            } catch (_: SecurityException) {
                _messages.tryEmit("Could not import lyrics: access to the file was denied")
            }
        }
    }

    fun changeTextScale(delta: Float) {
        viewModelScope.launch { preferences.setLyricsTextScale(textScale.value + delta) }
    }
}

/** Full-screen lyrics for the current track: synchronised, plain, or a prompt to add some. */
@Composable
fun LyricsScreen(onBack: () -> Unit, onMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val viewModel: LyricsViewModel = viewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val scale by viewModel.textScale.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import(uri)
    }
    val pickFile = { importer.launch(arrayOf("*/*")) }

    LaunchedEffect(viewModel) { viewModel.messages.collect { onMessage(it) } }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text(ui.trackTitle.ifEmpty { "Lyrics" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                actions = {
                    if (ui.trackId >= 0) {
                        Box {
                            DrifterIconButton(DrifterIcons.More, "Lyrics options", onClick = { menuOpen = true })
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                MenuItem(if (ui.hasLyrics) "Edit lyrics" else "Write or paste lyrics", DrifterIcons.Edit) {
                                    menuOpen = false
                                    editing = true
                                }
                                MenuItem("Import a file (.lrc or .txt)", DrifterIcons.Folder) { menuOpen = false; pickFile() }
                                MenuItem("Larger text", DrifterIcons.Add) { viewModel.changeTextScale(0.1f) }
                                MenuItem("Smaller text", DrifterIcons.ChevronDown) { viewModel.changeTextScale(-0.1f) }
                                if (ui.hasLyrics) {
                                    MenuItem("Remove lyrics", DrifterIcons.Delete) { menuOpen = false; removing = true }
                                }
                            }
                        }
                    }
                },
            )
            Box(modifier = Modifier.weight(1f)) {
                when {
                    !ui.loaded -> LoadingPanel()
                    ui.trackId < 0 -> MessagePanel(
                        icon = DrifterIcons.Lyrics,
                        title = "Nothing is playing",
                        body = "Lyrics appear here for the track that is playing.",
                    )
                    !ui.hasLyrics -> MessagePanel(
                        icon = DrifterIcons.Lyrics,
                        title = "No lyrics for this track",
                        body = "Drifter shows lyrics stored inside the file, or ones you import or write. " +
                            "A synchronised .lrc file scrolls with the music.",
                    ) {
                        FilledTonalButton(onClick = pickFile) { Text("Import a file") }
                        OutlinedButton(onClick = { editing = true }) { Text("Write or paste") }
                    }
                    ui.lyrics.synced -> SyncedLyrics(ui = ui, scale = scale, viewModel = viewModel)
                    else -> PlainLyrics(ui = ui, scale = scale)
                }
            }
            if (ui.hasLyrics && ui.lyrics.synced) {
                OffsetBar(offsetMs = ui.userOffsetMs, onNudge = viewModel::nudgeOffset)
            }
        }
    }

    // Lyrics that were typed or imported are the user's own work: one press in a menu must not lose them.
    if (removing) {
        ConfirmDialog(
            title = "Remove these lyrics?",
            body = "The lyrics Drifter keeps for this track are removed, with their timing, and cannot be brought back. " +
                "The music file is not changed: lyrics stored inside it are shown again the next time it is played.",
            confirmLabel = "Remove",
            onConfirm = {
                removing = false
                viewModel.remove()
            },
            onDismiss = { removing = false },
        )
    }

    if (editing) {
        LyricsEditor(
            initial = ui.rawText,
            onSave = { text ->
                editing = false
                viewModel.save(text)
            },
            onDismiss = { editing = false },
        )
    }
}

@Composable
private fun SyncedLyrics(ui: LyricsUi, scale: Float, viewModel: LyricsViewModel) {
    val position by viewModel.positionMs.collectAsStateWithLifecycle()
    // Derived so the list recomposes when the active line changes, not on every position tick.
    val active by remember(ui.lyrics, ui.userOffsetMs) {
        derivedStateOf { ui.lyrics.activeIndex(position, ui.userOffsetMs) }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(active) {
        // Follow the music, but never fight the reader's own scrolling.
        if (active >= 0 && !listState.isScrollInProgress) {
            listState.animateScrollToItem((active - LINES_ABOVE_ACTIVE).coerceAtLeast(0))
        }
    }
    val base = MaterialTheme.typography.titleMedium
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Spacing.xl, vertical = Spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        itemsIndexed(ui.lyrics.lines) { index, line ->
            val isActive = index == active
            Text(
                // An empty timed line is an instrumental gap; show it so it can still be tapped.
                text = line.text.ifEmpty { "♪" },
                style = base.copy(
                    fontSize = base.fontSize * scale,
                    lineHeight = base.lineHeight * scale,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                ),
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    // Which line is being sung is shown by colour and weight; a screen reader is told too.
                    .semantics { selected = isActive }
                    .clickable(onClickLabel = "Play from this line") { viewModel.seekToLine(line.timeMs) }
                    .heightIn(min = Spacing.touchTarget)
                    .padding(vertical = Spacing.xs),
            )
        }
    }
}

@Composable
private fun PlainLyrics(ui: LyricsUi, scale: Float) {
    val base = MaterialTheme.typography.bodyLarge
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Spacing.xl, vertical = Spacing.xl),
    ) {
        itemsIndexed(ui.lyrics.lines) { _, line ->
            Text(
                text = line.text,
                style = base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            )
        }
    }
}

/** Timing correction for lyrics that run early or late. */
@Composable
private fun OffsetBar(offsetMs: Long, onNudge: (Long) -> Unit) {
    val seconds = offsetMs / 1000.0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = when {
                offsetMs == 0L -> "Timing: as written"
                offsetMs > 0 -> "Timing: lyrics %.1f s earlier".format(seconds)
                else -> "Timing: lyrics %.1f s later".format(-seconds)
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onNudge(-OFFSET_STEP_MS) }) { Text("Later") }
        TextButton(onClick = { onNudge(OFFSET_STEP_MS) }) { Text("Earlier") }
    }
}

@Composable
private fun LyricsEditor(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lyrics") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Type or paste lyrics. Lines like [01:23.45] text are synchronised.") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 360.dp),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private const val LINES_ABOVE_ACTIVE = 2
private const val OFFSET_STEP_MS = 500L
