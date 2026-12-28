package com.acegears.drifter.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage

/**
 * Album or track artwork. The image keeps its own proportions ([ContentScale.Fit] by default,
 * so nothing is cropped or stretched) and a neutral glyph shows until, or instead of, the
 * image when there is none.
 */
@Composable
fun Artwork(
    uri: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallback: ImageVector = DrifterIcons.Track,
    contentScale: ContentScale = ContentScale.Fit,
    shape: Shape = MaterialTheme.shapes.small,
) {
    var loaded by remember(uri) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Icon(
                imageVector = fallback,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxSize(0.45f),
            )
        }
        if (uri.isNotEmpty()) {
            AsyncImage(
                model = uri,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onSuccess = { loaded = true },
                onError = { loaded = false },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
