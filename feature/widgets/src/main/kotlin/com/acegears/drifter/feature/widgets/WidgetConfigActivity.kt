package com.acegears.drifter.feature.widgets

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.DrifterTheme
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.ThemeId
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings for one widget. The launcher opens it when a widget is added and again from the
 * widget's own menu. Each widget on the home screen keeps its own settings.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        // Leaving without saving must not add a half-configured widget.
        setResult(RESULT_CANCELED, result)
        val glanceId = try {
            GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId)
        } catch (_: IllegalArgumentException) {
            null
        }
        if (glanceId == null) {
            finish()
            return
        }
        enableEdgeToEdge()
        val deps = widgetDependencies(this)
        setContent {
            val prefs by deps.preferences().preferences.collectAsStateWithLifecycle(initialValue = null)
            DrifterTheme(spec = ThemeCatalog.spec(ThemeId.fromKey(prefs?.themeKey))) {
                WidgetConfigScreen(
                    glanceId = glanceId,
                    appThemeKey = prefs?.themeKey,
                    onCancel = { finish() },
                    onSaved = {
                        setResult(RESULT_OK, result)
                        finish()
                    },
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(glanceId: GlanceId, appThemeKey: String?, onCancel: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<WidgetSettings?>(null) }
    LaunchedEffect(glanceId) {
        settings = WidgetSettings.from(getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId))
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Widget settings") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Close, "Cancel", onClick = onCancel) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            val current = settings
            if (current != null) {
                val change: ((WidgetSettings) -> WidgetSettings) -> Unit = { transform -> settings = transform(current) }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    WidgetPreview(current, appThemeKey)
                    ChipRow("Theme", WidgetTheme.entries, current.theme, { it.label }) { picked -> change { it.copy(theme = picked) } }
                    OpacityRow(current.backgroundOpacity) { value -> change { it.copy(backgroundOpacity = value) } }
                    ToggleRow("Show artwork", current.showArtwork) { on -> change { it.copy(showArtwork = on) } }
                    ChipRow("Artwork shape", ArtworkShape.entries, current.artworkShape, { it.label }) { picked ->
                        change { it.copy(artworkShape = picked) }
                    }
                    ChipRow("Accent", WidgetAccent.entries, current.accent, { it.label }) { picked -> change { it.copy(accent = picked) } }
                    ChipRow("Corners", WidgetCorners.entries, current.corners, { it.label }) { picked ->
                        change { it.copy(corners = picked) }
                    }
                    ToggleRow("Shuffle button", current.showShuffle) { on -> change { it.copy(showShuffle = on) } }
                    ToggleRow("Repeat button", current.showRepeat) { on -> change { it.copy(showRepeat = on) } }
                    ToggleRow("Favorite button", current.showFavorite) { on -> change { it.copy(showFavorite = on) } }
                    ToggleRow("Larger text", current.largeText) { on -> change { it.copy(largeText = on) } }
                    ToggleRow("Compact: hide artist and progress", current.compact) { on -> change { it.copy(compact = on) } }
                }
                Button(
                    onClick = {
                        scope.launch {
                            // Save was pressed: what follows is finished even if this screen is closed
                            // at that moment, so the widget is never left drawn from half-kept settings.
                            withContext(NonCancellable) {
                                updateAppWidgetState(context, glanceId) { prefs -> current.writeTo(prefs) }
                                DrifterWidget().update(context, glanceId)
                            }
                            onSaved()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.lg),
                ) { Text("Save") }
            }
        }
    }
}

/**
 * How the widget will look with these settings, at its 4 × 2 size. The shuffle, repeat and
 * favourite buttons, the extra controls of the larger sizes, are shown too so every switch
 * has a visible effect here.
 */
@Composable
private fun WidgetPreview(settings: WidgetSettings, appThemeKey: String?) {
    val colors = widgetColors(settings, appThemeKey, artworkAccentRgb = if (settings.showArtwork) SAMPLE_ART_RGB else null)
    val scale = if (settings.largeText) 1.2f else 1f
    val artShape = when (settings.artworkShape) {
        ArtworkShape.SQUARE -> RectangleShape
        ArtworkShape.ROUNDED -> RoundedCornerShape(10)
        ArtworkShape.CIRCLE -> CircleShape
    }
    // A stand-in wallpaper, so the background opacity can be judged.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Spacing.lg)
            .clip(MaterialTheme.shapes.medium)
            .background(Brush.linearGradient(listOf(Color(0xFF2B5876), Color(0xFF4E4376), Color(0xFFB06AB3))))
            .padding(Spacing.xl)
            .semantics { contentDescription = "Preview of the widget" },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(settings.corners.radiusDp.dp))
                .background(colors.background)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (settings.showArtwork) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(artShape)
                        .background(Color(0xFF000000 or SAMPLE_ART_RGB.toLong())),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(DrifterIcons.Track, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Track title", color = colors.text, fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!settings.compact) {
                    Text("Artist", color = colors.textSecondary, fontSize = (12 * scale).sp, maxLines = 1)
                    Box(Modifier.fillMaxWidth().heightIn(min = 3.dp).background(colors.textSecondary.copy(alpha = 0.25f))) {
                        Box(Modifier.fillMaxWidth(0.4f).heightIn(min = 3.dp).background(colors.accent))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (settings.showShuffle) PreviewIcon(DrifterIcons.Shuffle, colors.textSecondary)
                    PreviewIcon(DrifterIcons.SkipPrevious, colors.text)
                    Box(Modifier.size(30.dp).clip(CircleShape).background(colors.accent), contentAlignment = Alignment.Center) {
                        Icon(DrifterIcons.Play, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
                    }
                    PreviewIcon(DrifterIcons.SkipNext, colors.text)
                    if (settings.showRepeat) PreviewIcon(DrifterIcons.Repeat, colors.textSecondary)
                    if (settings.showFavorite) PreviewIcon(DrifterIcons.Heart, colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun PreviewIcon(icon: ImageVector, tint: Color) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
}

@Composable
private fun <T> ChipRow(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(modifier = Modifier.padding(vertical = Spacing.sm)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = Spacing.lg))
        LazyRow(
            contentPadding = PaddingValues(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(options) { option ->
                FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
            }
        }
    }
}

@Composable
private fun OpacityRow(percent: Int, onChange: (Int) -> Unit) {
    val text = if (percent == 0) "Transparent" else "$percent%"
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
        Text("Background opacity: $text", style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = percent.toFloat(),
            onValueChange = { onChange((it / 5).roundToInt() * 5) },
            valueRange = 0f..100f,
            modifier = Modifier.semantics {
                contentDescription = "Background opacity"
                stateDescription = text
            },
        )
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** The colour of the sample artwork in the preview. */
private const val SAMPLE_ART_RGB = 0xC2572B
