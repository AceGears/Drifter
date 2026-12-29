package com.acegears.drifter.feature.musicplayer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.acegears.drifter.core.designsystem.Artwork
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.core.model.CarouselStyle
import kotlin.math.abs
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

internal data class CarouselItem(val title: String, val artist: String, val artworkUri: String)

/** How the listener has set the carousel up. */
internal data class CarouselPrefs(
    val style: CarouselStyle = CarouselStyle.CENTERED_CLASSIC,
    val sizeFraction: Float = 0.72f,
    val spacing: Dp = 16.dp,
    val reflection: Boolean = false,
    val singleStep: Boolean = true,
)

/**
 * The artwork carousel: one track per page, the current one centred. Pages are created
 * lazily, so the size of the library does not matter.
 *
 * [currentIndex] is where the carousel should rest; when the listener swipes to another
 * page, [onSettled] reports it. Tapping the centred artwork calls [onTap]; tapping a
 * neighbour brings it to the centre.
 */
@Composable
internal fun TrackCarousel(
    items: List<CarouselItem>,
    currentIndex: Int,
    prefs: CarouselPrefs,
    isPlaying: Boolean,
    onSettled: (Int) -> Unit,
    onTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val count by rememberUpdatedState(items.size)
    val target = currentIndex.coerceIn(0, items.lastIndex)
    val latestTarget by rememberUpdatedState(target)
    val latestOnSettled by rememberUpdatedState(onSettled)
    val pagerState = rememberPagerState(initialPage = target) { count }
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val style = prefs.style

    // Follow playback: when the current track changes elsewhere, bring its artwork to the centre.
    LaunchedEffect(target) {
        if (pagerState.settledPage != target) {
            if (motion.enabled) pagerState.animateScrollToPage(target) else pagerState.scrollToPage(target)
        }
    }
    // Report a page the listener swiped to. Scrolls made to follow playback end on the target
    // and are therefore not reported back.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.drop(1).collect { page ->
            if (page != latestTarget) latestOnSettled(page)
        }
    }

    // The vinyl styles turn the record while music plays.
    val spin = remember { Animatable(0f) }
    val spins = (style == CarouselStyle.ROTATING_VINYL || style == CarouselStyle.HALF_VINYL) &&
        isPlaying && motion.enabled && !motion.reduced
    LaunchedEffect(spins) {
        while (spins) {
            spin.animateTo(spin.value + 360f, tween(durationMillis = SPIN_MS, easing = LinearEasing))
            spin.snapTo(spin.value % 360f)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val vertical = style == CarouselStyle.VERTICAL
        val showReflection = prefs.reflection && !vertical
        // Captured here: the constraints are not reachable from inside the nested layout scopes.
        val boxWidth = maxWidth
        val boxHeight = maxHeight
        val available = minOf(boxWidth, boxHeight * if (showReflection) 0.74f else 1f)
        val itemSize = available * prefs.sizeFraction
        val fling = PagerDefaults.flingBehavior(
            state = pagerState,
            pagerSnapDistance = PagerSnapDistance.atMost(if (prefs.singleStep) 1 else FREE_SWIPE_PAGES),
        )
        val page: @Composable (Int) -> Unit = { index ->
            val item = items.getOrNull(index)
            if (item != null) {
                CarouselPage(
                    item = item,
                    index = index,
                    style = style,
                    size = itemSize,
                    pagerState = pagerState,
                    spinDegrees = { spin.value },
                    onClick = {
                        if (index == pagerState.currentPage) {
                            onTap(index)
                        } else {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                    },
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (vertical) {
                VerticalPager(
                    state = pagerState,
                    pageSize = PageSize.Fixed(itemSize),
                    pageSpacing = prefs.spacing,
                    contentPadding = PaddingValues(vertical = ((boxHeight - itemSize) / 2).coerceAtLeast(0.dp)),
                    flingBehavior = fling,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) { page(it) }
            } else {
                HorizontalPager(
                    state = pagerState,
                    pageSize = PageSize.Fixed(itemSize),
                    pageSpacing = prefs.spacing,
                    contentPadding = PaddingValues(horizontal = ((boxWidth - itemSize) / 2).coerceAtLeast(0.dp)),
                    flingBehavior = fling,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false),
                ) { page(it) }
                if (showReflection) {
                    Reflection(uri = items[pagerState.currentPage.coerceIn(0, items.lastIndex)].artworkUri, size = itemSize)
                }
            }
        }
    }
}

@Composable
private fun CarouselPage(
    item: CarouselItem,
    index: Int,
    style: CarouselStyle,
    size: Dp,
    pagerState: PagerState,
    spinDegrees: () -> Float,
    onClick: () -> Unit,
) {
    val shape: Shape = when (style) {
        CarouselStyle.ROTATING_VINYL -> CircleShape
        CarouselStyle.CYBERNETIC -> CutCornerShape(14.dp)
        CarouselStyle.MINIMALIST -> RectangleShape
        else -> MaterialTheme.shapes.large
    }
    val flat = style == CarouselStyle.MINIMALIST || style == CarouselStyle.CYBERNETIC
    val accent = MaterialTheme.colorScheme.primary
    val hole = MaterialTheme.colorScheme.background
    Box(
        modifier = Modifier
            .size(size)
            // The centred artwork draws above its neighbours where styles overlap.
            .zIndex(-abs(pagerState.currentPage - index).toFloat())
            .graphicsLayer {
                // Read in the draw phase so scrolling never recomposes the page.
                val offset = pagerState.getOffsetDistanceInPages(index).coerceIn(-2f, 2f)
                applyStyle(style, offset)
                if (style == CarouselStyle.ROTATING_VINYL && index == pagerState.currentPage) rotationZ = spinDegrees()
            }
            .semantics { contentDescription = "${item.title}, ${unknownIfEmpty(item.artist, "artist")}" }
            .clickable(onClickLabel = "Play or pause", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (style == CarouselStyle.HALF_VINYL) {
            VinylDisc(
                label = accent,
                modifier = Modifier
                    .size(size * 0.9f)
                    .offset(x = size * 0.3f)
                    .graphicsLayer { if (index == pagerState.currentPage) rotationZ = spinDegrees() },
            )
        }
        Artwork(
            uri = item.artworkUri,
            contentDescription = null,
            shape = shape,
            modifier = Modifier
                .fillMaxSize()
                .then(if (flat) Modifier else Modifier.shadow(12.dp, shape))
                .then(if (style == CarouselStyle.CYBERNETIC) Modifier.cyberFrame(accent) else Modifier),
        )
        if (style == CarouselStyle.ROTATING_VINYL) {
            // The spindle hole that makes round artwork read as a record.
            Box(Modifier.size(size * 0.08f).clip(CircleShape).background(hole))
        }
    }
}

/** Position-dependent transform of one page. [offset] is 0 at the centre, ±1 one page away. */
private fun GraphicsLayerScope.applyStyle(style: CarouselStyle, offset: Float) {
    val distance = abs(offset).coerceAtMost(1f)
    when (style) {
        CarouselStyle.CENTERED_CLASSIC, CarouselStyle.VERTICAL, CarouselStyle.HALF_VINYL -> {
            scale(1f - 0.18f * distance)
            alpha = 1f - 0.45f * distance
        }
        CarouselStyle.FLOATING -> {
            scale(1f - 0.14f * distance)
            translationY = -14.dp.toPx() * (1f - distance)
            alpha = 1f - 0.35f * distance
        }
        CarouselStyle.PERSPECTIVE_3D -> {
            cameraDistance = 12f * density
            rotationY = offset.coerceIn(-1f, 1f) * 38f
            scale(1f - 0.12f * distance)
        }
        CarouselStyle.COVER_FLOW -> {
            cameraDistance = 12f * density
            rotationY = offset.coerceIn(-1f, 1f) * 55f
            translationX = offset * size.width * 0.38f
            scale(1f - 0.22f * distance)
        }
        CarouselStyle.DIAGONAL -> {
            translationY = -offset * size.height * 0.22f
            rotationZ = -offset * 5f
            scale(1f - 0.15f * distance)
        }
        CarouselStyle.ROTATING_VINYL -> {
            scale(1f - 0.2f * distance)
            alpha = 1f - 0.4f * distance
        }
        CarouselStyle.CYBERNETIC -> {
            scale(1f - 0.1f * distance)
            alpha = 1f - 0.6f * distance
        }
        CarouselStyle.MINIMALIST -> alpha = 1f - 0.3f * distance
    }
}

private fun GraphicsLayerScope.scale(value: Float) {
    scaleX = value
    scaleY = value
}

/** Corner brackets and fine scan lines over the artwork. */
private fun Modifier.cyberFrame(color: Color): Modifier = drawWithContent {
    drawContent()
    val line = 2.dp.toPx()
    val arm = size.minDimension * 0.16f
    val inset = line / 2
    val corners = listOf(
        Triple(Offset(inset, inset), Offset(arm, 0f), Offset(0f, arm)),
        Triple(Offset(size.width - inset, inset), Offset(-arm, 0f), Offset(0f, arm)),
        Triple(Offset(inset, size.height - inset), Offset(arm, 0f), Offset(0f, -arm)),
        Triple(Offset(size.width - inset, size.height - inset), Offset(-arm, 0f), Offset(0f, -arm)),
    )
    for ((corner, horizontal, vertical) in corners) {
        drawLine(color, corner, corner + horizontal, strokeWidth = line)
        drawLine(color, corner, corner + vertical, strokeWidth = line)
    }
    val gap = 4.dp.toPx()
    var y = 0f
    while (y < size.height) {
        drawLine(Color.Black.copy(alpha = 0.14f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        y += gap
    }
}

/** A record: grooves, a coloured label and a spindle hole. */
@Composable
private fun VinylDisc(label: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2
        drawCircle(Color(0xFF0B0B0D), radius)
        for (ring in 1..6) {
            drawCircle(Color.White.copy(alpha = 0.06f), radius * (0.42f + ring * 0.085f), style = Stroke(width = 1.dp.toPx()))
        }
        // A highlight wedge so the rotation is visible.
        drawArc(
            color = Color.White.copy(alpha = 0.05f),
            startAngle = -20f,
            sweepAngle = 40f,
            useCenter = true,
        )
        drawCircle(label, radius * 0.34f)
        drawCircle(Color(0xFF0B0B0D), radius * 0.05f)
    }
}

/** A faded mirror image of the centred artwork. */
@Composable
private fun Reflection(uri: String, size: Dp) {
    Box(
        modifier = Modifier
            .size(width = size, height = size * 0.3f)
            .clipToBounds(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Artwork(
            uri = uri,
            contentDescription = null,
            shape = RectangleShape,
            modifier = Modifier
                .requiredSize(size)
                .offset(y = size * 0.35f)
                .graphicsLayer {
                    scaleY = -1f
                    alpha = 0.3f
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    // Fade out towards what is, after flipping, the bottom of the reflection.
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = this.size.height, endY = this.size.height * 0.6f),
                        blendMode = BlendMode.DstIn,
                    )
                },
        )
    }
}

private const val SPIN_MS = 9_000
private const val FREE_SWIPE_PAGES = 6
