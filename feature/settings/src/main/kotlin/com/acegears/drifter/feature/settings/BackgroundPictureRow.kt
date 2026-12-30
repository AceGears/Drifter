package com.acegears.drifter.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.Spacing

/**
 * A picture of the user's as the background of the four modes: chosen in Android's own
 * chooser, taken away again here. The row says which picture is shown, or that the one
 * chosen cannot be read any more, and what the shade over it is there for.
 */
@Composable
internal fun BackgroundPictureRow(highContrast: Boolean, viewModel: SettingsViewModel) {
    val picture by viewModel.backgroundPicture.collectAsStateWithLifecycle()
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.chooseBackgroundPicture(uri)
    }
    Column(modifier = Modifier.fillMaxWidth().padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.sm)) {
        Text("Background picture", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = backgroundPictureWords(picture, highContrast),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = Spacing.md),
        )
        // One under the other: side by side they do not fit a narrow screen at a large font size.
        TextButton(onClick = { choose.launch(arrayOf("image/*")) }) {
            Text(if (picture == null || picture == BackgroundPicture.None) "Choose a picture" else "Choose another picture")
        }
        if (picture != null && picture != BackgroundPicture.None) {
            TextButton(onClick = viewModel::removeBackgroundPicture) { Text("Remove the picture") }
        }
    }
}

private const val WHAT_IT_IS =
    "A picture of yours behind the four modes, in place of a theme's ambience. It is only read, never copied or changed. " +
        "As much of the theme's colour is laid over it as its brightest or darkest part needs for the words to stay " +
        "readable: a picture that suits the theme shows clearly, one that does not shows faintly."

internal fun backgroundPictureWords(picture: BackgroundPicture?, highContrast: Boolean): String {
    val notNow = if (highContrast) " Not drawn while high contrast is on." else ""
    return when (picture) {
        null -> "Looking for the picture chosen."
        BackgroundPicture.None -> "None chosen. $WHAT_IT_IS$notNow"
        is BackgroundPicture.Shown -> "Chosen: ${picture.name}. $WHAT_IT_IS$notNow"
        BackgroundPicture.Unreadable ->
            "The picture chosen can no longer be read: it was moved or deleted, or Android took Drifter's access to it back. " +
                "Nothing is drawn. Choose it again, or another, or remove it."
    }
}
