package com.acegears.drifter.app

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import com.acegears.drifter.core.model.Video
import com.acegears.drifter.feature.capture.CameraRecorderScreen
import com.acegears.drifter.feature.capture.ScreenRecorderScreen
import com.acegears.drifter.feature.capture.TextToSpeechScreen
import com.acegears.drifter.feature.musiceditor.AudioEditorViewModel
import com.acegears.drifter.feature.videoeditor.VideoEditorViewModel
import com.acegears.drifter.feature.videoplayer.VideoPlayerViewModel
import com.acegears.drifter.media.export.SavedRecording

/**
 * The text-to-speech, screen recorder and video recorder overlays, and where each sends what
 * it made: a sound to the sound editor, a video to the video player or the Video Editor.
 * Called from [DrifterRoot]'s box, between the overlays drawn below and above these.
 */
@Composable
internal fun RecordingOverlays(
    overlays: List<Overlay>,
    open: (Overlay) -> Unit,
    close: (Overlay) -> Unit,
    enter: EnterTransition,
    exit: ExitTransition,
    audioEditor: AudioEditorViewModel,
    videoEditor: VideoEditorViewModel,
    videoPlayer: VideoPlayerViewModel,
) {
    // The recorders and text-to-speech hand their result on by closing themselves first,
    // so the editor they open need not be drawn above them.
    AnimatedVisibility(visible = Overlay.TEXT_TO_SPEECH in overlays, enter = enter, exit = exit) {
        TextToSpeechScreen(
            onClose = { close(Overlay.TEXT_TO_SPEECH) },
            onEdit = { saved ->
                audioEditor.openSource(saved.uri, saved.name)
                close(Overlay.TEXT_TO_SPEECH)
                open(Overlay.AUDIO_EDITOR)
            },
        )
    }
    AnimatedVisibility(visible = Overlay.SCREEN_RECORDER in overlays, enter = enter, exit = exit) {
        ScreenRecorderScreen(
            onClose = { close(Overlay.SCREEN_RECORDER) },
            onPlay = { saved ->
                videoPlayer.open(listOf(saved.asVideo()), 0)
                open(Overlay.VIDEO)
            },
            onEdit = { saved ->
                videoEditor.newProjectFromFiles(listOf(Uri.parse(saved.uri)))
                close(Overlay.SCREEN_RECORDER)
                open(Overlay.VIDEO_EDITOR)
            },
        )
    }
    AnimatedVisibility(visible = Overlay.CAMERA in overlays, enter = enter, exit = exit) {
        CameraRecorderScreen(
            onClose = { close(Overlay.CAMERA) },
            // The camera's picture and the player's are both separate window surfaces and
            // must not be stacked: the camera screen is left before either opens.
            onPlay = { saved ->
                videoPlayer.open(listOf(saved.asVideo()), 0)
                close(Overlay.CAMERA)
                open(Overlay.VIDEO)
            },
            onEdit = { saved ->
                videoEditor.newProjectFromFiles(listOf(Uri.parse(saved.uri)))
                close(Overlay.CAMERA)
                open(Overlay.VIDEO_EDITOR)
            },
        )
    }
}

/**
 * A recording Drifter has just saved, as the video player wants it. It has no library id
 * here (-1), so it plays but no position or favourite is remembered for it.
 */
private fun SavedRecording.asVideo(): Video = Video(
    id = -1,
    uri = uri,
    title = name.substringBeforeLast('.'),
    fileName = name,
    folderPath = "",
    durationMs = durationMs,
    width = 0,
    height = 0,
    sizeBytes = 0,
    mimeType = "video/mp4",
    dateAddedSec = System.currentTimeMillis() / 1000,
    dateModifiedSec = System.currentTimeMillis() / 1000,
)
