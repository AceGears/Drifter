package com.acegears.drifter.feature.visualizer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.acegears.drifter.core.common.PerformancePlan
import com.acegears.drifter.core.datastore.PerformanceMonitor
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.core.designsystem.LocalMotion
import com.acegears.drifter.media.dsp.AnalysisFrame
import com.acegears.drifter.media.dsp.AudioAnalyzer
import com.acegears.drifter.media.dsp.VisualizerBars
import com.acegears.drifter.media.dsp.VisualizerPlacement
import com.acegears.drifter.media.dsp.VisualizerSmoother
import com.acegears.drifter.media.dsp.VisualizerMotion
import com.acegears.drifter.media.dsp.VisualizerStyle
import com.acegears.drifter.media.playback.VisualizerTap
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** How the visualizer is set up, from Settings. */
data class VisualizerSettings(
    val style: VisualizerStyle = VisualizerStyle.OFF,
    val sensitivity: Float = 1f,
    val smoothing: Float = 0.4f,
    val bars: Int = 32,
    val rainbow: Boolean = false,
    val delayMs: Int = 120,
)

@HiltViewModel
class VisualizerViewModel @Inject constructor(
    private val tap: VisualizerTap,
    preferences: UserPreferencesRepository,
    monitor: PerformanceMonitor,
) : ViewModel() {

    /** Whether, and how often, a visualizer may be redrawn now (performance mode, battery saver, heat, heavy work). */
    val plan: StateFlow<PerformancePlan> = monitor.plan

    val settings: StateFlow<VisualizerSettings> = preferences.preferences
        .map { prefs ->
            VisualizerSettings(
                style = VisualizerStyle.fromKey(prefs.visualizerStyle),
                sensitivity = prefs.visualizerSensitivity,
                smoothing = prefs.visualizerSmoothing,
                bars = prefs.visualizerBars.coerceIn(8, AudioAnalyzer.BANDS),
                rainbow = prefs.visualizerRainbow,
                delayMs = prefs.visualizerDelayMs,
            )
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VisualizerSettings())

    /** False while the sound being played cannot be analysed (surround or high-resolution output). */
    val available: StateFlow<Boolean> = tap.available

    /** Says a visualizer is on screen, so the sound is analysed; [release] when it leaves. */
    fun acquire() = tap.acquire()

    fun release() = tap.release()

    fun read(atNanos: Long, into: AnalysisFrame): Boolean = tap.read(atNanos, into)
}

/**
 * The moving figures a visualizer is drawn from: the frame of sound now being heard, smoothed
 * so it is fit to look at. Stepped once per screen frame by [rememberMusicVisualizer]; read
 * while drawing, never during composition, so a new frame redraws without recomposing.
 */
@Stable
class MusicVisualizer internal constructor() {
    internal val frame = AnalysisFrame()
    internal val bands = VisualizerSmoother(AudioAnalyzer.BANDS)
    internal val scalars = VisualizerSmoother(SCALARS)
    internal val bars = FloatArray(AudioAnalyzer.BANDS)
    internal val barPeaks = FloatArray(AudioAnalyzer.BANDS)
    internal val wave = FloatArray(AudioAnalyzer.WAVE_POINTS)
    private val scalarTarget = FloatArray(SCALARS)
    private var lastNanos = 0L

    // The two clocks the moving styles are drawn from (see VisualizerMotion): one that runs
    // faster the louder the sound is, and a record's, which runs up with sound and down without.
    private var travelClock = 0.0
    private var spinClock = 0.0
    private var spinSpeed = 0f
    internal val travel: Float get() = travelClock.toFloat()
    internal val spin: Float get() = spinClock.toFloat()

    /** The style in use; OFF while the visualizer is resting or switched off. */
    var style by mutableStateOf(VisualizerStyle.OFF)
        internal set

    /** Why no style is in use, in words for the screen; empty while one is. */
    var resting by mutableStateOf("")
        internal set
    internal var barCount by mutableIntStateOf(32)
    internal var rainbow by mutableStateOf(false)

    /** Changes once per frame. */
    private val tick = mutableLongStateOf(0L)

    /**
     * Called while drawing: reading the frame number there is what makes the drawing follow
     * each new frame, without anything being recomposed.
     */
    internal fun follow(): Long = tick.longValue

    val placement: VisualizerPlacement get() = style.placement

    internal val level: Float get() = scalars.values[LEVEL]
    internal val bass: Float get() = scalars.values[BASS]
    internal val mid: Float get() = scalars.values[MID]
    internal val treble: Float get() = scalars.values[TREBLE]
    internal val onset: Float get() = scalars.values[ONSET]

    /** How much larger than life the artwork should be drawn right now; 1 unless the style is Pulsating artwork. */
    fun artworkScale(): Float {
        if (style != VisualizerStyle.PULSING_ARTWORK) return 1f
        follow()
        return 1f + 0.05f * bass + 0.03f * onset
    }

    /** Moves everything on by one screen frame. Returns false once all is still. */
    internal fun advance(nowNanos: Long, heard: Boolean, settings: VisualizerSettings): Boolean {
        val dt = if (lastNanos == 0L) 1f / 60f else ((nowNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = nowNanos
        if (heard) {
            bands.step(frame.bands, dt, settings.smoothing, settings.sensitivity)
            // Loudness as measured is low for most music; lifted so the pulse uses its range.
            scalarTarget[LEVEL] = frame.level * LEVEL_GAIN
            scalarTarget[BASS] = frame.bass
            scalarTarget[MID] = frame.mid
            scalarTarget[TREBLE] = frame.treble
            scalarTarget[ONSET] = frame.onset
            scalars.step(scalarTarget, dt, settings.smoothing, settings.sensitivity)
            for (i in wave.indices) wave[i] += ((frame.wave[i] * settings.sensitivity).coerceIn(-1f, 1f) - wave[i]) * WAVE_FOLLOW
        } else {
            bands.step(null, dt, settings.smoothing, settings.sensitivity)
            scalars.step(null, dt, settings.smoothing, settings.sensitivity)
            for (i in wave.indices) wave[i] *= WAVE_FADE
        }
        VisualizerBars.resample(bands.values, bars, barCount)
        VisualizerBars.resample(bands.peaks, barPeaks, barCount)
        travelClock += VisualizerMotion.travelStep(level, dt)
        spinSpeed = VisualizerMotion.spinSpeed(spinSpeed, heard, dt)
        spinClock += dt * spinSpeed
        tick.longValue = nowNanos
        // A record goes on turning for a moment after the sound has gone.
        val turning = style == VisualizerStyle.VINYL && spinSpeed > SPIN_AT_REST
        return heard || turning || !(bands.isSettled() && scalars.isSettled())
    }

    internal fun rest() {
        lastNanos = 0L
    }

    private companion object {
        const val SCALARS = 5
        const val LEVEL = 0
        const val BASS = 1
        const val MID = 2
        const val TREBLE = 3
        const val ONSET = 4
        const val LEVEL_GAIN = 2.5f
        const val WAVE_FOLLOW = 0.6f
        const val WAVE_FADE = 0.85f
        const val SPIN_AT_REST = 0.01f
    }
}

/**
 * The visualizer for the music now playing, as chosen in Settings. It runs only while
 * [isPlaying] (and for the moment after, while the picture settles), only while this is on
 * screen, and not at all when animations are off, reduced motion is on, the performance plan
 * says so (battery saver, a hot phone, an export or recording in progress; see
 * `PerformancePolicy`) or the sound cannot be analysed: its [MusicVisualizer.style] is then OFF.
 */
@Composable
fun rememberMusicVisualizer(isPlaying: Boolean): MusicVisualizer {
    val viewModel: VisualizerViewModel = viewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val available by viewModel.available.collectAsStateWithLifecycle()
    val motion = LocalMotion.current
    val plan by viewModel.plan.collectAsStateWithLifecycle()

    val visualizer = remember { MusicVisualizer() }
    val resting = !motion.enabled || motion.reduced || plan.visualizerEvery == 0 || !available
    val style = if (resting) VisualizerStyle.OFF else settings.style
    visualizer.style = style
    visualizer.resting = when {
        settings.style == VisualizerStyle.OFF -> "No visualizer is chosen. Choose a style in Settings."
        plan.visualizerEvery == 0 ->
            "Visualizers rest while the phone saves battery or is hot, and during an export or a recording, as chosen under Performance in Settings."
        !motion.enabled -> "Visualizers rest while animations are off."
        motion.reduced -> "Visualizers rest while reduced motion is on."
        !available -> "This sound cannot be drawn: visualizers read 16-bit mono and stereo sound."
        else -> ""
    }
    visualizer.barCount = settings.bars
    visualizer.rainbow = settings.rainbow

    val current by rememberUpdatedState(settings)
    val pace by rememberUpdatedState(plan)
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(style != VisualizerStyle.OFF, isPlaying, owner) {
        if (style == VisualizerStyle.OFF) return@LaunchedEffect
        // Only while Drifter is on screen: when it is left, the sound stops being analysed.
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.acquire()
            try {
                var moving = true
                var screenFrame = 0L
                while (isPlaying || moving) {
                    withFrameNanos { now ->
                        // At half rate every second screen frame is left as it was drawn.
                        if (pace.drawsOn(screenFrame++)) {
                            val heard = viewModel.read(now - current.delayMs * 1_000_000L, visualizer.frame)
                            moving = visualizer.advance(now, heard, current)
                        }
                    }
                }
            } finally {
                visualizer.rest()
                viewModel.release()
            }
        }
    }
    return visualizer
}
