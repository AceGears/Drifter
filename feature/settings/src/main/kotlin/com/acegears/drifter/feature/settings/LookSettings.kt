package com.acegears.drifter.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.common.AccentColors
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.LocalThemeSpec
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.ThemeId
import com.acegears.drifter.media.dsp.VisualizerStyle
import kotlin.math.roundToInt

private val ACCENT_NAMES = listOf("Coral", "Amber", "Lime", "Mint", "Teal", "Sky", "Indigo", "Violet", "Pink", "Silver")
private val CORNERS = listOf(-1 to "Theme's own", 2 to "Square", 10 to "Soft", 18 to "Round", 26 to "Extra round")
private val BAR_COUNTS = listOf(8, 16, 24, 32, 48)

/** The accent colour and corner roundness chosen instead of the theme's own. */
internal fun SettingsList.personalise(prefs: UserPreferences, viewModel: SettingsViewModel) {
    together {
        row(key = "accent", find = "Accent colour " + ACCENT_NAMES.joinToString(" ")) {
            val spec = LocalThemeSpec.current
            val adaptive = ThemeId.fromKey(prefs.themeKey) == ThemeId.ADAPTIVE_ARTWORK
            val behind = spec.surfaceRaised.toArgb() and 0xFFFFFF
            Column(modifier = Modifier.padding(vertical = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text("Accent colour", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = Spacing.lg))
                Text(
                    text = if (adaptive) {
                        "The Adaptive Artwork theme takes its accent from the artwork; a colour chosen here is used by the other themes."
                    } else {
                        "Any colour is nudged lighter or darker only as far as needed to stay readable on this theme."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    item(key = "theme") {
                        AccentSwatch(name = "The theme's own colour", color = null, selected = prefs.accentColor < 0) { viewModel.setAccentColor(-1) }
                    }
                    items(AccentColors.PRESETS.size, key = { AccentColors.PRESETS[it] }) { index ->
                        val rgb = AccentColors.PRESETS[index]
                        AccentSwatch(
                            name = ACCENT_NAMES[index],
                            // Shown as it will look on this theme, after any nudge for readability.
                            color = Color(0xFF000000.toInt() or AccentColors.derive(rgb, behind).accent),
                            selected = prefs.accentColor == rgb,
                        ) { viewModel.setAccentColor(rgb) }
                    }
                }
            }
        }
        stepSliderRow(
            key = "accent-hue",
            title = "Or any colour round the wheel",
            value = hueOf(prefs.accentColor),
            range = 0..350,
            step = 10,
            valueText = { hueName(it) },
            onChange = { viewModel.setAccentColor(AccentColors.fromHue(it.toFloat())) },
        )
    }
    row(key = "corners", find = "Corners " + CORNERS.joinToString(" ") { it.second }) {
        ChipsRow(
            title = "Corners",
            options = CORNERS,
            selected = CORNERS.firstOrNull { it.first == prefs.cornerRadiusDp } ?: CORNERS.first(),
            label = { it.second },
            onSelect = { viewModel.setCornerRadiusDp(it.first) },
        )
    }
}

/** The music visualizer shown on Now Playing. */
internal fun SettingsList.visualizer(prefs: UserPreferences, viewModel: SettingsViewModel) {
    val style = VisualizerStyle.fromKey(prefs.visualizerStyle)
    val on = style != VisualizerStyle.OFF
    section("visualizer-header", "Visualizer")
    together {
        row(key = "visualizer-style", find = "Shown on Now Playing style " + VisualizerStyle.entries.joinToString(" ") { it.label }) {
            ChipsRow(
                title = "Shown on Now Playing",
                options = VisualizerStyle.entries,
                selected = style,
                label = { it.label },
                onSelect = { viewModel.setVisualizerStyle(it.key) },
            )
        }
        infoRow(
            key = "visualizer-note",
            title = "Drawn from the music itself",
            subtitle = "The picture is worked out from the sound Drifter is playing, with no microphone. It rests while " +
                "animations are off, reduced motion is on or the phone is saving battery, and for surround or " +
                "high-resolution sound, which it cannot read.",
        )
    }
    if (on) {
        stepSliderRow(
            key = "visualizer-sensitivity",
            title = "Sensitivity",
            value = (prefs.visualizerSensitivity * 100).roundToInt(),
            range = 50..250,
            step = 10,
            valueText = { "$it %" },
            onChange = { viewModel.setVisualizerSensitivity(it / 100f) },
        )
        stepSliderRow(
            key = "visualizer-smoothing",
            title = "Smoothing",
            value = (prefs.visualizerSmoothing * 100).roundToInt(),
            range = 0..100,
            step = 10,
            valueText = { if (it <= 20) "$it % (lively)" else if (it >= 80) "$it % (calm)" else "$it %" },
            onChange = { viewModel.setVisualizerSmoothing(it / 100f) },
        )
        row(key = "visualizer-bars", find = "Bars number count") {
            ChipsRow(
                title = "Bars",
                options = BAR_COUNTS,
                selected = BAR_COUNTS.firstOrNull { it == prefs.visualizerBars } ?: 32,
                label = { it.toString() },
                onSelect = viewModel::setVisualizerBars,
            )
        }
        switchRow(
            key = "visualizer-rainbow",
            title = "Colour across the spectrum",
            subtitle = "Low notes to high in different colours, instead of the accent colour",
            checked = prefs.visualizerRainbow,
            onChange = viewModel::setVisualizerRainbow,
        )
        stepSliderRow(
            key = "visualizer-delay",
            title = "Timing",
            value = prefs.visualizerDelayMs,
            range = 0..600,
            step = 20,
            valueText = { "$it ms later. Raise it if the picture runs ahead of the sound, as with Bluetooth." },
            onChange = viewModel::setVisualizerDelayMs,
        )
    }
}

@Composable
private fun AccentSwatch(name: String, color: Color?, selected: Boolean, onSelect: () -> Unit) {
    val shown = color ?: LocalThemeSpec.current.accent
    Box(
        modifier = Modifier
            .size(Spacing.touchTarget)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(shown)
                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // The chosen one carries a mark as well as a heavier ring: not told by colour alone.
            if (selected) Icon(DrifterIcons.Check, contentDescription = null, tint = contentOn(shown), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun <T> ChipsRow(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(modifier = Modifier.padding(vertical = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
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

private fun contentOn(color: Color): Color = Color(0xFF000000.toInt() or AccentColors.textOn(color.toArgb() and 0xFFFFFF))

/** The colour wheel position nearest to [rgb], in tens of degrees; 0 when no colour is chosen. */
private fun hueOf(rgb: Int): Int {
    if (rgb < 0) return 0
    val r = (rgb shr 16 and 0xFF) / 255f
    val g = (rgb shr 8 and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    val high = maxOf(r, g, b)
    val low = minOf(r, g, b)
    if (high - low < 0.01f) return 0
    val hue = when (high) {
        r -> ((g - b) / (high - low)).mod(6f)
        g -> (b - r) / (high - low) + 2f
        else -> (r - g) / (high - low) + 4f
    } * 60f
    return ((hue / 10f).roundToInt() * 10).mod(360)
}

private fun hueName(degrees: Int): String = when (degrees) {
    in 0..10, in 345..360 -> "Red"
    in 11..40 -> "Orange"
    in 41..70 -> "Yellow"
    in 71..160 -> "Green"
    in 161..200 -> "Cyan"
    in 201..260 -> "Blue"
    in 261..290 -> "Violet"
    else -> "Pink"
}
