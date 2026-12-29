package com.acegears.drifter.feature.videoeditor

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.media.library.VideoRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class VideoPickerViewModel @Inject constructor(private val repository: VideoRepository) : ViewModel() {
    /** The videos Drifter lists, without those hidden in the Video tab. */
    val videos: StateFlow<List<Video>> =
        combine(repository.videos, repository.states) { list, states -> list.filterNot { states[it.id]?.hidden == true } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val permissions: Array<String> get() = repository.requiredPermissions

    fun hasAccess(): Boolean = repository.hasPermission()

    /** Reads the library; call once access has been given. */
    fun load() = repository.start()

    suspend fun thumbnail(video: Video, widthPx: Int): Bitmap? = repository.thumbnail(video, widthPx)
}

private val THUMBNAIL_WIDTH = 96.dp

/**
 * Chooses videos from the library. With [multiple], videos are ticked and added together in
 * the order they were ticked; otherwise the first one tapped is taken.
 */
@Composable
internal fun VideoPicker(
    title: String,
    multiple: Boolean,
    /** True when shown full screen; inside a mode the bottom bar already keeps clear of the system bar. */
    fullScreen: Boolean,
    onBack: () -> Unit,
    onPicked: (List<Video>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: VideoPickerViewModel = viewModel()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(viewModel.hasAccess()) }
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(listOf<Long>()) }
    // What was granted is read back from Android: after choosing some videos (Android 14+)
    // "all videos" comes back refused although there is now something to list.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = viewModel.hasAccess() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = viewModel.hasAccess() }
    LaunchedEffect(granted) { if (granted) viewModel.load() }

    val shown = remember(videos, query) {
        val needle = query.trim().lowercase()
        val newestFirst = videos.sortedByDescending { it.dateAddedSec }
        if (needle.isEmpty()) newestFirst else newestFirst.filter { it.title.lowercase().contains(needle) || it.fileName.lowercase().contains(needle) }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = if (fullScreen) Modifier.fillMaxSize().navigationBarsPadding() else Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    if (granted) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it.take(80) },
                            placeholder = { Text("Search your videos") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(end = Spacing.sm),
                        )
                    } else {
                        Text(title)
                    }
                },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            when {
                !granted -> MessagePanel(
                    icon = DrifterIcons.ModeVideo,
                    title = "Drifter needs to see your videos",
                    body = "Allow access to list the videos on this phone. They are only read, never changed or uploaded. " +
                        "Or go back and choose files instead, which needs no access.",
                    actions = { Button(onClick = { ask.launch(viewModel.permissions) }) { Text("Allow access") } },
                )
                shown.isEmpty() -> MessagePanel(
                    icon = DrifterIcons.Search,
                    title = if (query.isBlank()) "No videos found" else "No matches",
                    body = if (query.isBlank()) "There are no videos on this phone that Drifter can list." else "No video matches \"${query.trim()}\".",
                )
                else -> {
                    LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = Spacing.sm)) {
                        items(shown, key = { it.id }, contentType = { "video" }) { video ->
                            val position = picked.indexOf(video.id)
                            PickRow(
                                video = video,
                                multiple = multiple,
                                // The number says where in the order this video will go.
                                order = if (position >= 0) position + 1 else 0,
                                thumbnail = viewModel::thumbnail,
                                onToggle = {
                                    if (!multiple) {
                                        onPicked(listOf(video))
                                    } else {
                                        picked = if (position >= 0) picked - video.id else picked + video.id
                                    }
                                },
                            )
                        }
                    }
                    if (multiple) {
                        Button(
                            onClick = {
                                val byId = videos.associateBy { it.id }
                                onPicked(picked.mapNotNull(byId::get))
                            },
                            enabled = picked.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                        ) {
                            Text(
                                when (picked.size) {
                                    0 -> "Tick the videos to use"
                                    1 -> "$title: 1 video"
                                    else -> "$title: ${picked.size} videos"
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickRow(
    video: Video,
    multiple: Boolean,
    order: Int,
    thumbnail: suspend (Video, Int) -> Bitmap?,
    onToggle: () -> Unit,
) {
    val widthPx = with(LocalDensity.current) { THUMBNAIL_WIDTH.roundToPx() }
    val bitmap by produceState<Bitmap?>(null, video.id, video.dateModifiedSec) { value = thumbnail(video, widthPx) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = order > 0, role = if (multiple) Role.Checkbox else Role.Button, onValueChange = { onToggle() })
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(
            modifier = Modifier
                .width(THUMBNAIL_WIDTH)
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.small)
                .background(Color.Black),
        ) {
            val picture = bitmap
            if (picture != null) {
                Image(
                    bitmap = picture.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(video.title.ifEmpty { video.fileName }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val details = listOfNotNull(
                if (video.durationMs > 0) TimeFormat.duration(video.durationMs) else null,
                if (video.width > 0 && video.height > 0) VideoLabels.resolution(video.width, video.height) else null,
                if (order > 0 && multiple) "number $order" else null,
            ).joinToString(" · ")
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (multiple) Checkbox(checked = order > 0, onCheckedChange = null)
    }
}
