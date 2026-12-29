package com.acegears.drifter.feature.musicplayer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.TextPromptDialog
import com.acegears.drifter.media.dsp.BiquadDesign
import com.acegears.drifter.media.dsp.EffectSettings
import com.acegears.drifter.media.dsp.EqBands
import com.acegears.drifter.media.dsp.EqPreset
import com.acegears.drifter.media.dsp.EqPresets
import com.acegears.drifter.media.playback.AudioEffectsController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class AudioEffectsViewModel @Inject constructor(
    private val controller: AudioEffectsController,
) : ViewModel() {
    val settings: StateFlow<EffectSettings> = controller.settings
    val customPresets: StateFlow<List<EqPreset>> = controller.customPresets

    fun update(transform: (EffectSettings) -> EffectSettings) = controller.update(transform)
    fun savePreset(name: String) = controller.savePreset(name)
    fun deletePreset(preset: EqPreset) = controller.deletePreset(preset)
}

/** The equaliser and audio-enhancement screen. Every change is heard immediately. */
@Composable
fun EqualizerScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: AudioEffectsViewModel = viewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val customPresets by viewModel.customPresets.collectAsStateWithLifecycle()
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val on = settings.enabled

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Equalizer") },
                navigationIcon = { DrifterIconButton(DrifterIcons.Back, "Back", onClick = onBack) },
                actions = {
                    TextButton(onClick = { viewModel.update { EffectSettings(enabled = it.enabled) } }) { Text("Reset") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = Spacing.xxl),
            ) {
                ToggleRow(
                    title = "Audio enhancement",
                    subtitle = "Applies to mono and stereo music. Surround and high-resolution output play unprocessed.",
                    checked = on,
                    onChange = { value -> viewModel.update { it.copy(enabled = value) } },
                )
                ResponseCurve(
                    settings = settings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    items(EqPresets.builtIn, key = { "builtin-" + it.name }) { preset ->
                        FilterChip(
                            selected = preset.gainsDb == settings.bandGainsDb,
                            onClick = { viewModel.update { it.copy(bandGainsDb = preset.gainsDb) } },
                            label = { Text(preset.name) },
                        )
                    }
                    items(customPresets, key = { "custom-" + it.name }) { preset ->
                        InputChip(
                            selected = preset.gainsDb == settings.bandGainsDb,
                            onClick = { viewModel.update { it.copy(bandGainsDb = preset.gainsDb) } },
                            label = { Text(preset.name) },
                        )
                    }
                    item(key = "save") {
                        InputChip(
                            selected = false,
                            onClick = { naming = true },
                            label = { Text("Save as preset") },
                            leadingIcon = { Icon(DrifterIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                    }
                }

                // A saved preset is deleted with a full-size button and a question, not with a
                // small cross inside its chip.
                customPresets.firstOrNull { it.gainsDb == settings.bandGainsDb }?.let { chosen ->
                    TextButton(
                        onClick = { deleting = chosen.name },
                        modifier = Modifier.padding(horizontal = Spacing.sm),
                    ) { Text("Delete preset \"${chosen.name}\"") }
                }

                SectionLabel("Bands")
                EqBands.FREQUENCIES.forEachIndexed { index, frequency ->
                    LevelRow(
                        label = frequencyLabel(frequency),
                        value = settings.bandGainsDb[index],
                        range = -EqBands.MAX_GAIN_DB..EqBands.MAX_GAIN_DB,
                        valueText = ::decibels,
                        enabled = on,
                        onChange = { gain ->
                            viewModel.update { current ->
                                current.copy(bandGainsDb = current.bandGainsDb.toMutableList().also { it[index] = gain })
                            }
                        },
                    )
                }

                SectionLabel("Tone")
                LevelRow("Preamp", settings.preampDb, -EqBands.MAX_GAIN_DB..EqBands.MAX_GAIN_DB, ::decibels, on) { v ->
                    viewModel.update { it.copy(preampDb = v) }
                }
                LevelRow("Bass", settings.bassDb, -EqBands.MAX_GAIN_DB..EqBands.MAX_GAIN_DB, ::decibels, on) { v ->
                    viewModel.update { it.copy(bassDb = v) }
                }
                LevelRow("Treble", settings.trebleDb, -EqBands.MAX_GAIN_DB..EqBands.MAX_GAIN_DB, ::decibels, on) { v ->
                    viewModel.update { it.copy(trebleDb = v) }
                }

                SectionLabel("Stereo")
                LevelRow("Balance", settings.balance, -1f..1f, ::balanceText, on) { v ->
                    viewModel.update { it.copy(balance = v) }
                }
                LevelRow("Width", settings.stereoWidth, 0f..2f, ::widthText, on && !settings.mono) { v ->
                    viewModel.update { it.copy(stereoWidth = v) }
                }
                ToggleRow(
                    title = "Mono audio",
                    subtitle = "Play the same sound in both ears",
                    checked = settings.mono,
                    enabled = on,
                    onChange = { value -> viewModel.update { it.copy(mono = value) } },
                )
                ToggleRow(
                    title = "Clipping protection",
                    subtitle = "Gently limits boosted audio so it cannot distort at full volume",
                    checked = settings.limiter,
                    enabled = on,
                    onChange = { value -> viewModel.update { it.copy(limiter = value) } },
                )
            }
        }
    }

    customPresets.firstOrNull { it.name == deleting }?.let { preset ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete preset \"${preset.name}\"?") },
            text = { Text("The preset is removed from the list. The sound stays as it is now.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePreset(preset)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }

    if (naming) {
        TextPromptDialog(
            title = "Save preset",
            label = "Name",
            confirmLabel = "Save",
            onConfirm = { name ->
                naming = false
                viewModel.savePreset(name)
            },
            onDismiss = { naming = false },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.lg, top = Spacing.xl, bottom = Spacing.xs),
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else 0.5f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A labelled horizontal slider: usable by touch, keyboard and screen reader alike. */
@Composable
private fun LevelRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: (Float) -> String,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    val alpha = if (enabled) 1f else 0.5f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            modifier = Modifier.width(64.dp),
        )
        Slider(
            value = value,
            onValueChange = { raw -> onChange(snap(raw, range)) },
            valueRange = range,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .semantics {
                    contentDescription = label
                    stateDescription = valueText(value)
                },
        )
        Text(
            text = valueText(value),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            modifier = Modifier.width(64.dp),
        )
    }
}

/** Half-step snapping, with a detent at the centre so "exactly zero" is easy to hit. */
private fun snap(raw: Float, range: ClosedFloatingPointRange<Float>): Float {
    val step = if (range.endInclusive > 2f) 0.5f else 0.05f
    return ((raw / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)
}

/** The combined response of the bands and tone controls, from 20 Hz to 20 kHz. */
@Composable
private fun ResponseCurve(settings: EffectSettings, modifier: Modifier = Modifier) {
    val points = remember(settings.bandGainsDb, settings.bassDb, settings.trebleDb, settings.preampDb) {
        val rate = 48_000
        val filters = buildList {
            settings.bandGainsDb.forEachIndexed { index, gain ->
                if (gain != 0f) add(BiquadDesign.peaking(rate, EqBands.FREQUENCIES[index], gain.toDouble(), EqBands.Q))
            }
            if (settings.bassDb != 0f) add(BiquadDesign.lowShelf(rate, EqBands.BASS_SHELF_HZ, settings.bassDb.toDouble()))
            if (settings.trebleDb != 0f) add(BiquadDesign.highShelf(rate, EqBands.TREBLE_SHELF_HZ, settings.trebleDb.toDouble()))
        }
        FloatArray(CURVE_POINTS) { i ->
            val frequency = 20.0 * 1000.0.pow(i / (CURVE_POINTS - 1).toDouble())
            (settings.preampDb + filters.sumOf { it.magnitudeDb(frequency, rate) }).toFloat()
        }
    }
    val line = MaterialTheme.colorScheme.primary.copy(alpha = if (settings.enabled) 1f else 0.4f)
    val grid = MaterialTheme.colorScheme.outline
    Canvas(modifier = modifier.semantics { contentDescription = "Frequency response curve" }) {
        val span = 2 * CURVE_RANGE_DB
        fun y(db: Float) = size.height * (1 - (db.coerceIn(-CURVE_RANGE_DB, CURVE_RANGE_DB) + CURVE_RANGE_DB) / span)
        drawLine(grid, Offset(0f, y(0f)), Offset(size.width, y(0f)), strokeWidth = 1.dp.toPx())
        val path = Path()
        points.forEachIndexed { index, db ->
            val x = size.width * index / (points.size - 1)
            if (index == 0) path.moveTo(x, y(db)) else path.lineTo(x, y(db))
        }
        drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
    }
}

private const val CURVE_POINTS = 96
private const val CURVE_RANGE_DB = 18f

private fun frequencyLabel(hz: Double): String =
    if (hz >= 1_000) "${(hz / 1_000).roundToInt()} kHz" else "${hz.roundToInt()} Hz"

private fun decibels(value: Float): String {
    val rounded = (value * 10).roundToInt() / 10f
    return (if (rounded > 0) "+" else "") + rounded + " dB"
}

private fun balanceText(value: Float): String {
    val percent = (kotlin.math.abs(value) * 100).roundToInt()
    return when {
        percent == 0 -> "Centre"
        value < 0 -> "Left $percent%"
        else -> "Right $percent%"
    }
}

private fun widthText(value: Float): String = when {
    value <= 0.02f -> "Mono"
    kotlin.math.abs(value - 1f) < 0.02f -> "Normal"
    else -> "${(value * 100).roundToInt()}%"
}

/** Semitones for a pitch factor, and back. Shared with the Now Playing pitch control. */
internal fun pitchToSemitones(pitch: Float): Int = (12 * ln(pitch.toDouble()) / ln(2.0)).roundToInt()

internal fun semitonesToPitch(semitones: Int): Float = 2.0.pow(semitones / 12.0).toFloat()
