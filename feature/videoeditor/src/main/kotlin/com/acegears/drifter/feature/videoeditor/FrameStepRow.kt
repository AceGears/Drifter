package com.acegears.drifter.feature.videoeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import java.util.Locale

/**
 * One picture back, one picture on, and between them where the playhead is to the hundredth
 * of a second: fine enough to see a single frame's step, which the clock beside the slider
 * (whole seconds) is not. A step pauses the preview.
 */
@Composable
internal fun FrameStepRow(positionMs: Long, enabled: Boolean, onStep: (forward: Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DrifterIconButton(icon = DrifterIcons.FrameBack, description = "Back one frame", onClick = { onStep(false) }, enabled = enabled)
        val place = toTheHundredth(positionMs)
        Text(
            text = place,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = Spacing.md).semantics { contentDescription = "Playhead at $place" },
        )
        DrifterIconButton(icon = DrifterIcons.FrameForward, description = "Forward one frame", onClick = { onStep(true) }, enabled = enabled)
    }
}

/** A time with hundredths of a second, cut off and not rounded, so it never names a moment still to come: 1:05.36. */
internal fun toTheHundredth(ms: Long): String {
    val hundredths = ms.coerceAtLeast(0) / 10
    return String.format(Locale.ROOT, "%d:%02d.%02d", hundredths / 6000, (hundredths / 100) % 60, hundredths % 100)
}
