package com.acegears.drifter.feature.visualizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.media.dsp.VisualizerStyle

/**
 * The visualizer with the screen to itself: the style in use drawn over everything between
 * a button that closes it and the name of what is playing. When nothing is drawn it says
 * why, in the place of the picture, instead of showing an empty screen.
 */
@Composable
fun FullScreenVisualizer(visualizer: MusicVisualizer, title: String, artist: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DrifterIconButton(DrifterIcons.Close, "Close the full-screen visualizer", onClick = onClose)
            }
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val why = fullScreenWords(visualizer.style, visualizer.resting)
                if (why.isEmpty()) {
                    // The styles that go round the artwork go round a space of the same kind here.
                    VisualizerSurface(visualizer, modifier = Modifier.fillMaxSize(), artworkInset = minOf(maxWidth, maxHeight) * FULL_SCREEN_INSET)
                } else {
                    Text(
                        text = why,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = Spacing.xl),
                    )
                }
            }
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl, vertical = Spacing.md)) {
                // The names are the user's and may be long; they give way to the picture.
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (artist.isNotEmpty()) {
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** What the full screen says in place of a picture; empty when [style] draws one. */
internal fun fullScreenWords(style: VisualizerStyle, resting: String): String = when (style) {
    VisualizerStyle.OFF -> resting.ifEmpty { "The visualizer is resting." }
    VisualizerStyle.PULSING_ARTWORK ->
        "Pulsing artwork moves the artwork itself and has no picture of its own. Choose another style in Settings to fill the screen."
    else -> ""
}

/** How far in from the shorter side the middle space of the round styles begins, as a share of that side. */
internal const val FULL_SCREEN_INSET = 0.32f
