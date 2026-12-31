package com.acegears.drifter.feature.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.acegears.drifter.core.common.DominantColor
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.ArtworkSource
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.ThemeId
import com.acegears.drifter.core.designsystem.contentColorOn
import com.acegears.drifter.media.library.MusicRepository
import com.acegears.drifter.media.playback.NowPlayingStore
import com.acegears.drifter.media.playback.PlayerConnection
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Dependencies. Widgets are created by the system, not by Hilt, so they fetch what they need
// through an entry point.

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WidgetEntryPoint {
    fun nowPlaying(): NowPlayingStore
    fun preferences(): UserPreferencesRepository
    fun repository(): MusicRepository
    fun playerConnection(): PlayerConnection
}

internal fun widgetDependencies(context: Context): WidgetEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)

// Per-widget settings, stored in each widget instance's own Glance state.

internal enum class WidgetTheme(val key: String, val label: String) {
    FOLLOW_APP("app", "Same as Drifter"),
    DARK("dark", "Dark"),
    LIGHT("light", "Light"),
}

internal enum class ArtworkShape(val key: String, val label: String) {
    SQUARE("square", "Square"),
    ROUNDED("rounded", "Rounded"),
    CIRCLE("circle", "Circle"),
}

internal enum class WidgetCorners(val key: String, val label: String, val radiusDp: Int) {
    SQUARE("square", "Square", 0),
    ROUNDED("rounded", "Rounded", 16),
    EXTRA("extra", "Extra round", 28),
}

/** Where the widget's accent comes from: the theme, the playing track's artwork, or a fixed colour. */
internal enum class WidgetAccent(val key: String, val label: String, val rgb: Int? = null) {
    THEME("theme", "Theme"),
    ARTWORK("artwork", "From artwork"),
    CORAL("coral", "Coral", 0xFF6B5E),
    AMBER("amber", "Amber", 0xFFB020),
    MINT("mint", "Mint", 0x2FD6A0),
    SKY("sky", "Sky", 0x3FA9F5),
    VIOLET("violet", "Violet", 0x9B7BFF),
}

internal data class WidgetSettings(
    val theme: WidgetTheme = WidgetTheme.FOLLOW_APP,
    /** 0 is fully transparent, 100 opaque. */
    val backgroundOpacity: Int = 100,
    val showArtwork: Boolean = true,
    val artworkShape: ArtworkShape = ArtworkShape.ROUNDED,
    val accent: WidgetAccent = WidgetAccent.ARTWORK,
    val corners: WidgetCorners = WidgetCorners.ROUNDED,
    val showShuffle: Boolean = true,
    val showRepeat: Boolean = true,
    val showFavorite: Boolean = true,
    val largeText: Boolean = false,
    /** Compact hides the artist line and the progress bar. */
    val compact: Boolean = false,
) {
    fun writeTo(prefs: MutablePreferences) {
        prefs[THEME] = theme.key
        prefs[OPACITY] = backgroundOpacity.coerceIn(0, 100)
        prefs[SHOW_ARTWORK] = showArtwork
        prefs[ARTWORK_SHAPE] = artworkShape.key
        prefs[ACCENT] = accent.key
        prefs[CORNERS] = corners.key
        prefs[SHOW_SHUFFLE] = showShuffle
        prefs[SHOW_REPEAT] = showRepeat
        prefs[SHOW_FAVORITE] = showFavorite
        prefs[LARGE_TEXT] = largeText
        prefs[COMPACT] = compact
    }

    companion object {
        private val THEME = stringPreferencesKey("theme")
        private val OPACITY = intPreferencesKey("background_opacity")
        private val SHOW_ARTWORK = booleanPreferencesKey("show_artwork")
        private val ARTWORK_SHAPE = stringPreferencesKey("artwork_shape")
        private val ACCENT = stringPreferencesKey("accent")
        private val CORNERS = stringPreferencesKey("corners")
        private val SHOW_SHUFFLE = booleanPreferencesKey("show_shuffle")
        private val SHOW_REPEAT = booleanPreferencesKey("show_repeat")
        private val SHOW_FAVORITE = booleanPreferencesKey("show_favorite")
        private val LARGE_TEXT = booleanPreferencesKey("large_text")
        private val COMPACT = booleanPreferencesKey("compact")

        fun from(prefs: Preferences): WidgetSettings {
            val defaults = WidgetSettings()
            return WidgetSettings(
                theme = WidgetTheme.entries.firstOrNull { it.key == prefs[THEME] } ?: defaults.theme,
                backgroundOpacity = prefs[OPACITY] ?: defaults.backgroundOpacity,
                showArtwork = prefs[SHOW_ARTWORK] ?: defaults.showArtwork,
                artworkShape = ArtworkShape.entries.firstOrNull { it.key == prefs[ARTWORK_SHAPE] } ?: defaults.artworkShape,
                accent = WidgetAccent.entries.firstOrNull { it.key == prefs[ACCENT] } ?: defaults.accent,
                corners = WidgetCorners.entries.firstOrNull { it.key == prefs[CORNERS] } ?: defaults.corners,
                showShuffle = prefs[SHOW_SHUFFLE] ?: defaults.showShuffle,
                showRepeat = prefs[SHOW_REPEAT] ?: defaults.showRepeat,
                showFavorite = prefs[SHOW_FAVORITE] ?: defaults.showFavorite,
                largeText = prefs[LARGE_TEXT] ?: defaults.largeText,
                compact = prefs[COMPACT] ?: defaults.compact,
            )
        }
    }
}

// Colours

internal data class WidgetColors(
    val background: Color,
    val text: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
)

/**
 * The colours of a widget: its theme, with the accent the owner chose. An accent that does
 * not come from the theme is adjusted until it is readable on the widget's background.
 */
internal fun widgetColors(settings: WidgetSettings, appThemeKey: String?, artworkAccentRgb: Int?): WidgetColors {
    val spec = when (settings.theme) {
        WidgetTheme.FOLLOW_APP -> ThemeCatalog.spec(ThemeId.fromKey(appThemeKey))
        WidgetTheme.DARK -> ThemeCatalog.spec(ThemeId.SIGNATURE)
        WidgetTheme.LIGHT -> ThemeCatalog.spec(ThemeId.PURE_LIGHT)
    }
    val chosenRgb = when (settings.accent) {
        WidgetAccent.THEME -> null
        // No artwork, or artwork switched off: fall back to the theme's accent.
        WidgetAccent.ARTWORK -> artworkAccentRgb
        else -> settings.accent.rgb
    }
    val accent = if (chosenRgb != null) {
        Color(0xFF000000.toInt() or DominantColor.readableOn(chosenRgb, spec.surface.toArgb() and 0xFFFFFF))
    } else {
        spec.accent
    }
    return WidgetColors(
        background = spec.surface.copy(alpha = settings.backgroundOpacity.coerceIn(0, 100) / 100f),
        text = spec.textPrimary,
        textSecondary = spec.textSecondary,
        accent = accent,
        onAccent = if (accent == spec.accent) spec.onAccent else contentColorOn(accent),
    )
}

// Artwork

internal class WidgetArt(val bitmap: Bitmap, val accentRgb: Int?)

/**
 * Loads artwork small enough for a widget (launchers cap the memory a widget may use) and
 * shapes it. Returns null when there is no artwork or it cannot be read.
 */
internal suspend fun loadWidgetArt(context: Context, uri: String, shape: ArtworkShape): WidgetArt? = withContext(Dispatchers.IO) {
    if (uri.isEmpty()) return@withContext null
    try {
        // The track's own cover, as on the screens; its album's picture only where that stands behind it.
        val picture = ArtworkSource.read(context, uri) ?: return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_ART_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(picture, 0, picture.size, options) ?: return@withContext null
        val pixels = IntArray(decoded.width * decoded.height)
        decoded.getPixels(pixels, 0, decoded.width, 0, 0, decoded.width, decoded.height)
        WidgetArt(shaped(decoded, shape), DominantColor.pick(pixels))
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun shaped(source: Bitmap, shape: ArtworkShape): Bitmap {
    if (shape == ArtworkShape.SQUARE) return source
    // A circle needs a square to sit in; the artwork is centred in it, not stretched.
    val side = if (shape == ArtworkShape.CIRCLE) minOf(source.width, source.height) else 0
    val width = if (side > 0) side else source.width
    val height = if (side > 0) side else source.height
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    if (side > 0) {
        shader.setLocalMatrix(android.graphics.Matrix().apply { setTranslate((side - source.width) / 2f, (side - source.height) / 2f) })
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
    val radius = if (shape == ArtworkShape.CIRCLE) side / 2f else minOf(width, height) * ROUNDED_FRACTION
    Canvas(output).drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), radius, radius, paint)
    return output
}

private const val MAX_ART_PX = 360
private const val ROUNDED_FRACTION = 0.1f

// Actions

/*
 * Every widget button goes through the same media controller the app's own screens use, so
 * there is one playback path. Media3's media-button receiver is not used here: on Android 8
 * and later it accepts only "play" keys, so next and previous sent that way would be dropped.
 */

internal class PlayPauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        // If the player was not running, this starts it and resumes the saved queue.
        withPlayer(context) { player -> player.togglePlayPause() }
    }
}

internal class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withPlayer(context) { player -> player.next() }
    }
}

internal class PreviousAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withPlayer(context) { player -> player.previous() }
    }
}

internal class ToggleFavoriteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val deps = widgetDependencies(context)
        deps.nowPlaying().awaitLoaded()
        val trackId = deps.nowPlaying().snapshot.value?.trackId ?: return
        val isFavorite = trackId in deps.repository().favoriteIds().first()
        deps.repository().setFavorite(trackId, !isFavorite)
        DrifterWidget().updateAll(context)
    }
}

internal class ToggleShuffleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withPlayer(context) { player -> player.setShuffle(!player.state.value.shuffle) }
    }
}

internal class CycleRepeatAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withPlayer(context) { player -> player.cycleRepeat() }
    }
}

/**
 * Runs [action] on the main thread once the player is connected and has its queue. A player
 * that was just started loads its saved queue a moment after connecting; acting before that
 * would act on an empty player. Gives up after a few seconds, for example when nothing was
 * ever queued.
 */
private suspend fun withPlayer(context: Context, action: (PlayerConnection) -> Unit) = withContext(Dispatchers.Main) {
    val player = widgetDependencies(context).playerConnection()
    player.connect()
    val ready = withTimeoutOrNull(CONNECT_TIMEOUT_MS) { player.state.first { it.connected && it.hasMedia } }
    if (ready != null) action(player)
}

private const val CONNECT_TIMEOUT_MS = 4_000L

/**
 * Redraws every widget when what they show changes: the playing track or its state, the
 * app theme, or the favourites. Event-driven; there is no timer here.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val nowPlaying: NowPlayingStore,
    private val preferences: UserPreferencesRepository,
    private val repository: MusicRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    /** Call once from Application.onCreate. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            nowPlaying.awaitLoaded()
            combine(
                nowPlaying.snapshot,
                preferences.preferences.map { it.themeKey }.distinctUntilChanged(),
                repository.favoriteIds(),
            ) { snapshot, theme, favorites -> Triple(snapshot, theme, favorites) }
                .distinctUntilChanged()
                .debounce(UPDATE_DEBOUNCE_MS)
                .collect { DrifterWidget().updateAll(context) }
        }
    }

    private companion object {
        const val UPDATE_DEBOUNCE_MS = 150L
    }
}
