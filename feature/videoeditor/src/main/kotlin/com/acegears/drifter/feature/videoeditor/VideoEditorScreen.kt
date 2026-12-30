package com.acegears.drifter.feature.videoeditor

import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.MessagePanel
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.TextPromptDialog
import com.acegears.drifter.media.export.PreviewState
import kotlinx.coroutines.launch

private val SIDE_PANEL_WIDTH = 380.dp

/** What the picture keeps of the height when the controls under it need more than there is. */
private val MIN_PREVIEW_HEIGHT = 96.dp

/**
 * The Video Editor workspace: a preview of the project as it stands, the clips on a timeline
 * and the tools for the selected clip. Everything is saved automatically as it is changed.
 *
 * [isCovered] is true while another screen (the export setup) lies on top; the preview is
 * paused then and the back gesture belongs to that screen.
 */
@Composable
fun VideoEditorScreen(
    isCovered: Boolean,
    onClose: () -> Unit,
    onExport: (projectId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: VideoEditorViewModel = viewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val preview by viewModel.previewState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var picking by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf(ClipPanel.NONE) }
    var renaming by rememberSaveable { mutableStateOf(false) }

    // Nothing open, for example after the project failed to load and was dismissed: nothing to show.
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(ui.project, ui.problem, ui.loading) {
        if (ui.project == null && ui.problem == null && !ui.loading) currentOnClose()
    }
    // However the editor is left, the player is freed and the last save is written.
    DisposableEffect(Unit) { onDispose { viewModel.close() } }
    LaunchedEffect(isCovered) { if (isCovered) viewModel.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.pause() }
    val view = LocalView.current
    DisposableEffect(preview.isPlaying) {
        view.keepScreenOn = preview.isPlaying
        onDispose { view.keepScreenOn = false }
    }
    BackHandler(enabled = !isCovered) {
        when {
            picking -> picking = false
            panel != ClipPanel.NONE -> panel = ClipPanel.NONE
            else -> onClose()
        }
    }

    val addFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addFiles(uris)
    }

    if (picking) {
        VideoPicker(
            title = "Add",
            multiple = true,
            fullScreen = true,
            onBack = { picking = false },
            onPicked = { videos ->
                picking = false
                viewModel.addVideos(videos)
            },
            modifier = modifier,
        )
        return
    }

    val project = ui.project
    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = {
                    Text(
                        text = project?.name ?: "Video Editor",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (project != null) {
                            Modifier.clickable(onClickLabel = "Rename the project") { renaming = true }
                        } else {
                            Modifier
                        },
                    )
                },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Close the editor", onClick = onClose) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                actions = {
                    TextButton(onClick = viewModel::undo, enabled = ui.canUndo) { Text("Undo") }
                    TextButton(onClick = viewModel::redo, enabled = ui.canRedo) { Text("Redo") }
                    Button(
                        onClick = {
                            scope.launch {
                                val id = viewModel.prepareExport()
                                if (id != null) onExport(id)
                            }
                        },
                        enabled = project?.isExportable == true && ui.missingSources.isEmpty(),
                        modifier = Modifier.padding(end = Spacing.sm),
                    ) { Text("Export") }
                },
            )
            if (project == null) {
                MessagePanel(
                    icon = DrifterIcons.ModeVideoEdit,
                    title = if (ui.problem != null) "This project cannot be opened" else "Opening…",
                    body = ui.problem ?: "Reading the videos.",
                )
            } else {
                val controls: @Composable (Modifier) -> Unit = { controlsModifier ->
                    EditorControls(
                        ui = ui,
                        project = project,
                        preview = preview,
                        viewModel = viewModel,
                        panel = panel,
                        onPanel = { panel = it },
                        onAddFromLibrary = { picking = true },
                        onAddFiles = { addFiles.launch(arrayOf("video/*")) },
                        modifier = controlsModifier,
                    )
                }
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // A phone on its side: the picture beside the controls rather than above them.
                    val sideBySide = maxWidth > maxHeight
                    if (sideBySide) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            PreviewPane(project, preview, viewModel, modifier = Modifier.weight(1f).fillMaxHeight())
                            controls(Modifier.width(SIDE_PANEL_WIDTH).fillMaxHeight().verticalScroll(rememberScrollState()))
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            PreviewPane(project, preview, viewModel, modifier = Modifier.weight(1f).fillMaxWidth())
                            // The controls take what they need, as before; only where that would leave the
                            // picture less than a strip do they scroll instead. On a small screen at a large
                            // font size they are taller than the screen, and their lowest rows could not be
                            // reached at all.
                            controls(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = (this@BoxWithConstraints.maxHeight - MIN_PREVIEW_HEIGHT).coerceAtLeast(MIN_PREVIEW_HEIGHT))
                                    .verticalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
            }
        }
    }

    if (renaming && project != null) {
        TextPromptDialog(
            title = "Rename the project",
            label = "Project name",
            confirmLabel = "Rename",
            initialValue = project.name,
            onConfirm = { name ->
                viewModel.rename(name)
                renaming = false
            },
            onDismiss = { renaming = false },
        )
    }
}

/**
 * The picture: the exported frame as the player draws it, each clip fitted inside it with
 * bars where its shape differs, as it will be in the export.
 */
@Composable
private fun PreviewPane(project: Project, preview: PreviewState, viewModel: VideoEditorViewModel, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (project.clips.isEmpty()) {
            MessagePanel(
                icon = DrifterIcons.ModeVideoEdit,
                title = "No clips",
                body = "This project is empty. Add clips below to carry on.",
            )
            return@Box
        }
        // The player draws the whole exported frame, bars included, so the view has its shape.
        Box(
            modifier = Modifier
                .padding(Spacing.sm)
                .aspectRatio(preview.frame.width.toFloat() / preview.frame.height)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { viewContext -> SurfaceView(viewContext).also(viewModel::attach) },
                onRelease = viewModel::detach,
                modifier = Modifier.matchParentSize(),
            )
            if (preview.isBuffering) CircularProgressIndicator(color = Color.White)
        }
        // Above the picture, which is a separate window surface and does not pass touches on.
        Box(
            modifier = Modifier
                .matchParentSize()
                .semantics { contentDescription = "Preview" }
                .clickable(onClickLabel = if (preview.isPlaying) "Pause" else "Play") { viewModel.togglePlay() },
        )
        val error = preview.error
        if (error != null) {
            Text(
                text = error,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(Spacing.md),
            )
        }
    }
}
