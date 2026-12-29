package com.acegears.drifter.feature.widgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.view.KeyEvent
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
import androidx.media3.session.MediaButtonReceiver
import com.acegears.drifter.core.common.DominantColor
import com.acegears.drifter.core.datastore.UserPreferencesRepository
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

internal data class WidgetSettings(
    val theme: WidgetTheme = WidgetTheme.FOLLOW_APP,
    /** 0 is fully transparent, 100 opaque. */
    val backgroundOpacity: Int = 100,
    val showArtwork: Boolean = true,
    val artworkShape: ArtworkShape = ArtworkShape.ROUNDED,
    val artworkAccent: Boolean = true,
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
        prefs[ARTWORK_ACCENT] = artworkAccent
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
        private val ARTWORK_ACCENT = booleanPreferencesKey("artwork_accent")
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
                artworkAccent = prefs[ARTWORK_ACCENT] ?: defaults.artworkAccent,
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

/** The colours of a widget: its theme, optionally with an accent taken from the artwork. */
internal fun widgetColors(settings: WidgetSettings, appThemeKey: String?, artworkAccentRgb: Int?): WidgetColors {
    val spec = when (settings.theme) {
        WidgetTheme.FOLLOW_APP -> ThemeCatalog.spec(ThemeId.fromKey(appThemeKey))
        WidgetTheme.DARK -> ThemeCatalog.spec(ThemeId.SIGNATURE)
        WidgetTheme.LIGHT -> ThemeCatalog.spec(ThemeId.PURE_LIGHT)
    }
    val accent = if (settings.artworkAccent && artworkAccentRgb != null) {
        Color(0xFF000000.toInt() or DominantColor.readableOn(artworkAccentRgb, spec.surface.toArgb() and 0xFFFFFF))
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
        val source = Uri.parse(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_ART_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return@withContext null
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

/**
 * A broadcast that reaches the media session exactly as a headset button would. If the
 * player is not running, the receiver starts it and the saved queue resumes. Each key gets
 * its own data URI so the system keeps a separate pending intent for each button.
 */
internal fun mediaKeyIntent(context: Context, keyCode: Int): Intent =
    Intent(Intent.ACTION_MEDIA_BUTTON)
        .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
        .setData(Uri.parse("drifter-widget://media-key/$keyCode"))
        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))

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

/** Runs [action] on the main thread once the player connection is up; gives up after a few seconds. */
private suspend fun withPlayer(context: Context, action: (PlayerConnection) -> Unit) = withContext(Dispatchers.Main) {
    val player = widgetDependencies(context).playerConnection()
    player.connect()
    val connected = withTimeoutOrNull(CONNECT_TIMEOUT_MS) { player.state.first { it.connected } }
    if (connected != null) action(player)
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
