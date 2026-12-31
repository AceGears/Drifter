package com.acegears.drifter.feature.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.acegears.drifter.core.common.NowPlayingSnapshot
import com.acegears.drifter.core.common.WidgetPlate
import com.acegears.drifter.core.model.RepeatMode

class DrifterWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DrifterWidget()
}

/**
 * The home-screen widget. One resizable widget with five layouts, chosen by the space the
 * launcher gives it: 2×1, 4×1, 2×2, 4×2 and 4×4.
 *
 * It draws from the saved now-playing snapshot, so it shows the last track even when the
 * player is not running. Its buttons use the same media controller as the app's screens,
 * which starts the player if needed; there is no separate playback path.
 */
class DrifterWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(110.dp, 40.dp), DpSize(250.dp, 40.dp), DpSize(110.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 250.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = widgetDependencies(context)
        // Read the saved state first, so the first frame is real content and not a spinner.
        deps.nowPlaying().awaitLoaded()
        provideContent {
            val settings = WidgetSettings.from(currentState<Preferences>())
            val snapshot by deps.nowPlaying().snapshot.collectAsState()
            val appPrefs by deps.preferences().preferences.collectAsState(initial = null)
            val favorites by deps.repository().favoriteIds().collectAsState(initial = emptySet())
            val artUri = if (settings.showArtwork) snapshot?.artworkUri.orEmpty() else ""
            val art by produceState<WidgetArt?>(null, artUri, settings.artworkShape) {
                value = loadWidgetArt(context, artUri, settings.artworkShape)
            }
            val colors = widgetColors(settings, appPrefs?.themeKey, art?.accentRgb)
            WidgetFrame(colors, settings.corners) {
                val playing = snapshot
                if (playing == null) {
                    EmptyContent(colors)
                } else {
                    PlayerContent(playing, playing.trackId in favorites, settings, colors, art)
                }
            }
        }
    }
}

private enum class WidgetLayout { COMPACT, BAR, SQUARE, EXPANDED, IMMERSIVE }

@Composable
private fun WidgetFrame(colors: WidgetColors, corners: WidgetCorners, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
    // Android rounds a widget's corners itself from Android 12. Before that it cannot, so
    // there the background is a picture of the rounded shape in the widget's own colour,
    // laid under everything else, in the place of a background colour.
    val plate = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && corners.radiusDp > 0
    var modifier = GlanceModifier.fillMaxSize()
    if (!plate) modifier = modifier.background(ColorProvider(colors.background)).cornerRadius(corners.radiusDp.dp)
    if (launch != null) modifier = modifier.clickable(actionStartActivity(launch))
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (plate) {
            val size = LocalSize.current
            val density = context.resources.displayMetrics.density
            val picture = remember(size, corners, colors.background, density) {
                roundedPlate(WidgetPlate.of(size.width.value, size.height.value, corners.radiusDp, density), colors.background.toArgb())
            }
            Image(
                provider = ImageProvider(picture),
                contentDescription = null,
                // Stretched to the widget: its place on the home screen may be larger than the size this layout was chosen for.
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxSize(),
            )
        }
        content()
    }
}

/** [plate] drawn in one colour, see-through outside its corners. */
internal fun roundedPlate(plate: WidgetPlate, argb: Int): Bitmap {
    val picture = Bitmap.createBitmap(plate.width, plate.height, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb }
    Canvas(picture).drawRoundRect(RectF(0f, 0f, plate.width.toFloat(), plate.height.toFloat()), plate.radius, plate.radius, paint)
    return picture
}

/** Nothing has been played yet: say so, and let a tap open the app. */
@Composable
private fun EmptyContent(colors: WidgetColors) {
    Row(modifier = GlanceModifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_mark),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ColorProvider(colors.accent)),
            modifier = GlanceModifier.size(28.dp),
        )
        Spacer(GlanceModifier.width(8.dp))
        Column {
            Text("Drifter", style = TextStyle(color = ColorProvider(colors.text), fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text("Tap to choose music", style = TextStyle(color = ColorProvider(colors.textSecondary), fontSize = 12.sp), maxLines = 1)
        }
    }
}

@Composable
private fun PlayerContent(
    playing: NowPlayingSnapshot,
    isFavorite: Boolean,
    settings: WidgetSettings,
    colors: WidgetColors,
    art: WidgetArt?,
) {
    val size = LocalSize.current
    val wide = size.width >= 200.dp
    val layout = when {
        size.height >= 220.dp && wide -> WidgetLayout.IMMERSIVE
        size.height >= 100.dp && wide -> WidgetLayout.EXPANDED
        size.height >= 100.dp -> WidgetLayout.SQUARE
        wide -> WidgetLayout.BAR
        else -> WidgetLayout.COMPACT
    }
    when (layout) {
        WidgetLayout.COMPACT -> Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Transport(playing, colors, buttonSize = 36.dp)
        }
        WidgetLayout.BAR -> Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (settings.showArtwork) {
                ArtworkImage(art, colors, GlanceModifier.size(36.dp))
                Spacer(GlanceModifier.width(8.dp))
            }
            Titles(playing, settings, colors, GlanceModifier.defaultWeight(), showArtist = false)
            Transport(playing, colors, buttonSize = 36.dp)
        }
        WidgetLayout.SQUARE -> Column(
            modifier = GlanceModifier.fillMaxSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (settings.showArtwork) {
                ArtworkImage(art, colors, GlanceModifier.defaultWeight().fillMaxWidth())
            } else {
                Titles(playing, settings, colors, GlanceModifier.defaultWeight().fillMaxWidth(), showArtist = !settings.compact)
            }
            Spacer(GlanceModifier.height(4.dp))
            Transport(playing, colors, buttonSize = 36.dp)
        }
        WidgetLayout.EXPANDED -> Row(
            modifier = GlanceModifier.fillMaxSize().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (settings.showArtwork) {
                ArtworkImage(art, colors, GlanceModifier.size(88.dp))
                Spacer(GlanceModifier.width(10.dp))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Titles(playing, settings, colors, GlanceModifier.fillMaxWidth(), showArtist = !settings.compact)
                if (!settings.compact) Progress(playing, colors)
                Controls(playing, isFavorite, settings, colors, buttonSize = 38.dp)
            }
        }
        WidgetLayout.IMMERSIVE -> Column(
            modifier = GlanceModifier.fillMaxSize().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (settings.showArtwork) {
                ArtworkImage(art, colors, GlanceModifier.defaultWeight().fillMaxWidth())
                Spacer(GlanceModifier.height(8.dp))
            }
            Titles(playing, settings, colors, GlanceModifier.fillMaxWidth(), showArtist = true)
            if (!settings.compact) Progress(playing, colors)
            Controls(playing, isFavorite, settings, colors, buttonSize = 44.dp)
        }
    }
}

@Composable
private fun ArtworkImage(art: WidgetArt?, colors: WidgetColors, modifier: GlanceModifier) {
    if (art != null) {
        // Fit keeps the artwork's own proportions; nothing is cropped or stretched.
        Image(provider = ImageProvider(art.bitmap), contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_track),
                contentDescription = null,
                colorFilter = ColorFilter.tint(ColorProvider(colors.textSecondary)),
                modifier = GlanceModifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun Titles(
    playing: NowPlayingSnapshot,
    settings: WidgetSettings,
    colors: WidgetColors,
    modifier: GlanceModifier,
    showArtist: Boolean,
) {
    val scale = if (settings.largeText) 1.2f else 1f
    Column(modifier = modifier) {
        Text(
            text = playing.title,
            style = TextStyle(color = ColorProvider(colors.text), fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        if (showArtist) {
            Text(
                text = playing.artist.ifEmpty { "Unknown artist" },
                style = TextStyle(color = ColorProvider(colors.textSecondary), fontSize = (12 * scale).sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Progress(playing: NowPlayingSnapshot, colors: WidgetColors) {
    LinearProgressIndicator(
        progress = playing.progress,
        modifier = GlanceModifier.fillMaxWidth().height(3.dp).padding(vertical = 0.dp),
        color = ColorProvider(colors.accent),
        backgroundColor = ColorProvider(colors.textSecondary.copy(alpha = 0.25f)),
    )
}

/** Previous, play or pause, next. */
@Composable
private fun Transport(playing: NowPlayingSnapshot, colors: WidgetColors, buttonSize: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ControlButton(
            icon = R.drawable.ic_widget_previous,
            description = "Previous track",
            action = actionRunCallback<PreviousAction>(),
            tint = colors.text,
            size = buttonSize,
        )
        ControlButton(
            icon = if (playing.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            description = if (playing.isPlaying) "Pause" else "Play",
            action = actionRunCallback<PlayPauseAction>(),
            tint = colors.onAccent,
            size = buttonSize,
            fill = colors.accent,
        )
        ControlButton(
            icon = R.drawable.ic_widget_next,
            description = "Next track",
            action = actionRunCallback<NextAction>(),
            tint = colors.text,
            size = buttonSize,
        )
    }
}

/** The transport plus whichever of shuffle, repeat and favourite the owner switched on. */
@Composable
private fun Controls(
    playing: NowPlayingSnapshot,
    isFavorite: Boolean,
    settings: WidgetSettings,
    colors: WidgetColors,
    buttonSize: Dp,
) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (settings.showShuffle) {
            // On and off differ in colour and in what a screen reader says.
            ControlButton(
                icon = R.drawable.ic_widget_shuffle,
                description = if (playing.shuffle) "Shuffle is on" else "Shuffle is off",
                action = actionRunCallback<ToggleShuffleAction>(),
                tint = if (playing.shuffle) colors.accent else colors.textSecondary,
                size = buttonSize,
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        Transport(playing, colors, buttonSize)
        Spacer(GlanceModifier.defaultWeight())
        if (settings.showRepeat) {
            ControlButton(
                icon = if (playing.repeatMode == RepeatMode.ONE) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat,
                description = when (playing.repeatMode) {
                    RepeatMode.OFF -> "Repeat is off"
                    RepeatMode.ALL -> "Repeating the queue"
                    RepeatMode.ONE -> "Repeating this track"
                },
                action = actionRunCallback<CycleRepeatAction>(),
                tint = if (playing.repeatMode == RepeatMode.OFF) colors.textSecondary else colors.accent,
                size = buttonSize,
            )
        }
        if (settings.showFavorite) {
            ControlButton(
                icon = if (isFavorite) R.drawable.ic_widget_heart_filled else R.drawable.ic_widget_heart,
                description = if (isFavorite) "Remove from favorites" else "Add to favorites",
                action = actionRunCallback<ToggleFavoriteAction>(),
                tint = if (isFavorite) colors.accent else colors.textSecondary,
                size = buttonSize,
            )
        }
    }
}

@Composable
private fun ControlButton(
    icon: Int,
    description: String,
    action: Action,
    tint: Color,
    size: Dp,
    fill: Color? = null,
) {
    // A filled button is a disc. Before Android 12 Android cannot round it, so the disc is a picture (as the widget's own background is).
    val disc = fill != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    var modifier = GlanceModifier.size(size).cornerRadius(size / 2).clickable(action)
    if (fill != null && !disc) modifier = modifier.background(ColorProvider(fill))
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (fill != null && disc) {
            val density = LocalContext.current.resources.displayMetrics.density
            val picture = remember(size, fill, density) {
                roundedPlate(WidgetPlate.of(size.value, size.value, radiusDp = size.value.toInt(), density = density), fill.toArgb())
            }
            Image(provider = ImageProvider(picture), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxSize())
        }
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            colorFilter = ColorFilter.tint(ColorProvider(tint)),
            modifier = GlanceModifier.size(size * 0.55f),
        )
    }
}
