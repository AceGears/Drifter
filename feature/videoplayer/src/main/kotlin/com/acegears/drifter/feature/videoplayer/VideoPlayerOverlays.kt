package com.acegears.drifter.feature.videoplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing

@Composable
internal fun ErrorPanel(
    message: String,
    hasNext: Boolean,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(Spacing.xl)
            .widthIn(max = 420.dp)
            .background(Scrim, RoundedCornerShape(16.dp))
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = OnVideo, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilledTonalButton(onClick = onRetry) { Text("Try again") }
            if (hasNext) OutlinedButton(onClick = onNext) { Text("Next video", color = OnVideo) }
            OutlinedButton(onClick = onClose) { Text("Close", color = OnVideo) }
        }
    }
}

/** Covers the player while it is locked: touches do nothing except reveal the unlock button. */
@Composable
internal fun LockedOverlay(showButton: Boolean, onTouch: () -> Unit, onUnlock: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onTouch() } },
    ) {
        if (showButton) {
            FilledTonalButton(
                onClick = onUnlock,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(bottom = Spacing.xxl),
            ) {
                Icon(DrifterIcons.Unlock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text("Unlock")
            }
        }
    }
}

/** What a gesture just changed: an icon, a few words and, for brightness and volume, a level bar. */
@Composable
internal fun GestureFeedbackPill(feedback: GestureFeedback) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .background(Scrim, RoundedCornerShape(16.dp))
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Icon(feedback.icon, contentDescription = null, tint = OnVideo, modifier = Modifier.size(24.dp))
                Text(feedback.text, color = OnVideo, style = MaterialTheme.typography.titleMedium)
            }
            feedback.level?.let { level ->
                LinearProgressIndicator(
                    progress = { level },
                    color = OnVideo,
                    trackColor = OnVideo.copy(alpha = 0.25f),
                    modifier = Modifier.width(160.dp).height(4.dp),
                )
            }
        }
    }
}
