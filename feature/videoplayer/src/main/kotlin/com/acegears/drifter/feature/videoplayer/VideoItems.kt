package com.acegears.drifter.feature.videoplayer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.TimeFormat
import com.acegears.drifter.core.common.VideoLabels
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.model.Video
import java.text.DateFormat
import java.util.Date

/** What can be done with one video from a list. */
internal class VideoActions(
    val onPlay: (VideoItem) -> Unit,
    val onPlayFromStart: (VideoItem) -> Unit,
    val onToggleFavorite: (VideoItem) -> Unit,
    val onHide: (VideoItem) -> Unit,
    val onDetails: (VideoItem) -> Unit,
    val onExport: (VideoItem) -> Unit,
    val onPlaylists: (VideoItem) -> Unit,
    val thumbnail: suspend (Video, Int) -> Bitmap?,
)

/** A still from the video, fitted (never cropped) in a 16:9 frame, with its length and how far it was watched. */
@Composable
internal fun VideoThumbnail(item: VideoItem, actions: VideoActions, modifier: Modifier = Modifier) {
    val widthPx = with(LocalDensity.current) { THUMBNAIL_WIDTH.roundToPx() }
    val bitmap by produceState<Bitmap?>(null, item.video.id, item.video.dateModifiedSec) {
        value = actions.thumbnail(item.video, widthPx)
    }
    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(MaterialTheme.shapes.small)
            .background(Color.Black),
    ) {
        val still = bitmap
        if (still != null) {
            Image(
                bitmap = still.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                DrifterIcons.ModeVideo,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.Center).size(28.dp),
            )
        }
        if (item.video.durationMs > 0) {
            Text(
                text = TimeFormat.duration(item.video.durationMs),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(Spacing.xs)
                    .background(Color.Black.copy(alpha = 0.7f), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = Spacing.xs),
            )
        }
        if (item.progress > 0f) {
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
            )
        }
    }
}

/** The line under a title: resolution, size, and whether it is a favourite or finished. */
private fun metaLine(item: VideoItem): String = listOfNotNull(
    VideoLabels.resolution(item.video.width, item.video.height).ifEmpty { null },
    VideoLabels.size(item.video.sizeBytes),
    if (item.isFavorite) "Favorite" else null,
    if (item.isCompleted) "Watched" else null,
).joinToString(" · ")

private fun spokenSummary(item: VideoItem): String = buildString {
    append(item.video.title)
    if (item.video.durationMs > 0) append(", ").append(TimeFormat.duration(item.video.durationMs))
    if (item.resumeMs > 0) append(", watched to ").append(TimeFormat.duration(item.resumeMs))
    if (item.isCompleted) append(", watched")
    if (item.isFavorite) append(", favorite")
}

@Composable
internal fun VideoGridCard(item: VideoItem, actions: VideoActions, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = "Play") { actions.onPlay(item) }
            .semantics(mergeDescendants = true) { contentDescription = spokenSummary(item) }
            .padding(Spacing.xs),
    ) {
        VideoThumbnail(item, actions, Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f).padding(top = Spacing.xs)) {
                Text(item.video.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    metaLine(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Size and length are Drifter's words and wrap; in a grid cell at the
                    // largest font size one line cut them (found by LargeTextTest).
                )
            }
            VideoMenu(item, actions)
        }
    }
}

@Composable
internal fun VideoListRow(item: VideoItem, actions: VideoActions, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Play") { actions.onPlay(item) }
            .semantics(mergeDescendants = true) { contentDescription = spokenSummary(item) }
            .padding(start = Spacing.lg, top = Spacing.sm, bottom = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        VideoThumbnail(item, actions, Modifier.width(LIST_THUMBNAIL_WIDTH))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.video.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                metaLine(item),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        VideoMenu(item, actions)
    }
}

@Composable
private fun VideoMenu(item: VideoItem, actions: VideoActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        DrifterIconButton(DrifterIcons.More, "More for ${item.video.title}", onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val pick: (() -> Unit) -> () -> Unit = { action ->
                {
                    open = false
                    action()
                }
            }
            if (item.resumeMs > 0) {
                DropdownMenuItem(text = { Text("Play from the beginning") }, onClick = pick { actions.onPlayFromStart(item) })
            }
            DropdownMenuItem(
                text = { Text(if (item.isFavorite) "Remove from favorites" else "Add to favorites") },
                onClick = pick { actions.onToggleFavorite(item) },
            )
            DropdownMenuItem(text = { Text("Add to a playlist") }, onClick = pick { actions.onPlaylists(item) })
            DropdownMenuItem(text = { Text("Trim, convert or extract sound") }, onClick = pick { actions.onExport(item) })
            DropdownMenuItem(text = { Text("Details") }, onClick = pick { actions.onDetails(item) })
            DropdownMenuItem(text = { Text("Hide from the library") }, onClick = pick { actions.onHide(item) })
        }
    }
}

@Composable
internal fun VideoDetailsDialog(item: VideoItem, onDismiss: () -> Unit) {
    val video = item.video
    val rows = buildList {
        add("File" to video.fileName)
        add("Folder" to video.folderPath)
        if (video.durationMs > 0) add("Length" to TimeFormat.duration(video.durationMs))
        if (video.width > 0 && video.height > 0) {
            add("Picture" to "${video.width} × ${video.height} (${VideoLabels.resolution(video.width, video.height)})")
        }
        add("Size" to VideoLabels.size(video.sizeBytes))
        if (video.mimeType.isNotEmpty()) add("Type" to video.mimeType)
        if (video.dateAddedSec > 0) {
            add("Added" to DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(video.dateAddedSec * 1000)))
        }
        when {
            item.isCompleted -> add("Watched" to "To the end")
            item.resumeMs > 0 -> add("Watched" to "Up to ${TimeFormat.duration(item.resumeMs)}")
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                rows.forEach { (label, value) ->
                    Column {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private val THUMBNAIL_WIDTH = 240.dp
private val LIST_THUMBNAIL_WIDTH = 128.dp
