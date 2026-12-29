package com.acegears.drifter.media.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.media.dsp.AnalysisFrame
import com.acegears.drifter.media.dsp.AudioAnalyzer
import com.acegears.drifter.media.dsp.EffectChain
import com.acegears.drifter.media.dsp.EffectSettings
import com.acegears.drifter.media.dsp.EqPreset
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Holds the audio-enhancement settings. The equaliser screen writes them, the audio thread
 * reads them, and they are saved shortly after the last change. A change is heard at once
 * because the processor picks up [current] on its next buffer.
 */
@Singleton
class AudioEffectsController @Inject constructor(
    private val preferences: UserPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _settings = MutableStateFlow(EffectSettings())
    val settings: StateFlow<EffectSettings> = _settings.asStateFlow()

    /** Read by the audio thread. */
    @Volatile
    internal var current: EffectSettings = EffectSettings()
        private set

    val customPresets: StateFlow<List<EqPreset>> = preferences.preferences
        .map { prefs -> prefs.customEqPresets.mapNotNull { EqPreset.decode(it) }.sortedBy { it.name.lowercase() } }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch {
            publish(EffectSettings.decode(preferences.current().effectsEncoded))
            // Save only what the user changes after the stored value has been loaded.
            _settings.drop(1).debounce(SAVE_DELAY_MS).collect { preferences.setEffectsEncoded(it.encode()) }
        }
    }

    fun update(transform: (EffectSettings) -> EffectSettings) = publish(transform(_settings.value).normalized())

    fun savePreset(name: String) {
        val preset = EqPreset(name.trim(), _settings.value.bandGainsDb)
        if (preset.name.isEmpty()) return
        scope.launch {
            // A preset saved under an existing name replaces it.
            customPresets.value.filter { it.name == preset.name }.forEach { preferences.removeCustomEqPreset(it.encode()) }
            preferences.addCustomEqPreset(preset.encode())
        }
    }

    fun deletePreset(preset: EqPreset) {
        scope.launch { preferences.removeCustomEqPreset(preset.encode()) }
    }

    private fun publish(next: EffectSettings) {
        current = next
        _settings.value = next
    }

    private companion object {
        const val SAVE_DELAY_MS = 400L
    }
}

/**
 * Runs [EffectChain] inside ExoPlayer's audio pipeline, and lets the visualizers listen to
 * what comes out. It handles 16-bit PCM in mono or stereo; any other format passes through
 * untouched (the processor reports itself inactive), so surround and high-resolution output
 * keep playing, without effects and without visualizers.
 *
 * [queueInput] runs on the audio thread: it must not allocate (beyond growing its scratch
 * buffer once) and must not wait for anything.
 */
internal class EffectsAudioProcessor(
    private val controller: AudioEffectsController,
    private val tap: VisualizerTap,
) : BaseAudioProcessor() {

    private var chain: EffectChain? = null
    private var applied: EffectSettings? = null
    private var analyzer: AudioAnalyzer? = null
    private var channels = 2
    private var scratch = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount in 1..2
        if (!supported) {
            chain = null
            analyzer = null
            tap.detach(unreadable = true)
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channels = inputAudioFormat.channelCount
        chain = EffectChain(inputAudioFormat.sampleRate, channels)
        analyzer = tap.attach(inputAudioFormat.sampleRate, channels)
        applied = null
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val byteCount = inputBuffer.remaining()
        if (byteCount == 0) return
        val output = replaceOutputBuffer(byteCount)
        val settings = controller.current
        val effects = chain
        val frames = byteCount / 2 / channels
        if (effects == null || !settings.enabled) {
            listenTo(inputBuffer, frames)
            output.put(inputBuffer)
            output.flip()
            return
        }
        if (settings !== applied) {
            effects.configure(settings)
            applied = settings
        }
        val sampleCount = byteCount / 2
        if (scratch.size < sampleCount) scratch = FloatArray(sampleCount)
        for (i in 0 until sampleCount) scratch[i] = inputBuffer.getShort() / 32768f
        effects.process(scratch, sampleCount / channels)
        // After the effects: the visualizers show what is heard.
        val listener = analyzer
        if (listener != null) {
            val now = System.nanoTime()
            if (tap.wanted) listener.feed(scratch, frames, now, tap.speed) else listener.skip(frames, now, tap.speed)
        }
        for (i in 0 until sampleCount) {
            output.putShort((scratch[i] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
        }
        output.flip()
    }

    /** Shows the samples in [buffer] to the visualizers without taking them out of it. */
    private fun listenTo(buffer: ByteBuffer, frames: Int) {
        val listener = analyzer ?: return
        val now = System.nanoTime()
        if (!tap.wanted) {
            // Only the clock is kept, so that it is right the moment someone looks.
            listener.skip(frames, now, tap.speed)
            return
        }
        listener.beginBlock(now, tap.speed)
        var at = buffer.position()
        if (channels == 1) {
            for (i in 0 until frames) {
                listener.push(buffer.getShort(at) / 32768f)
                at += 2
            }
        } else {
            for (i in 0 until frames) {
                listener.push((buffer.getShort(at) + buffer.getShort(at + 2)) / 65536f)
                at += 4
            }
        }
        listener.endBlock(now)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        chain?.reset()
        analyzer?.reset()
    }

    override fun onReset() {
        chain = null
        applied = null
        analyzer = null
        tap.detach(unreadable = false)
    }
}

/**
 * Where the visualizers get their picture of the sound. The audio processor attaches an
 * analyser for the format being played; screens say when they are looking ([acquire] and
 * [release]) and read the frame for the moment now being heard. While nobody looks, no
 * analysis is done.
 */
@Singleton
class VisualizerTap @Inject constructor() {
    private val watchers = AtomicInteger()

    /** Read by the audio thread: whether anyone is looking. */
    @Volatile
    internal var wanted = false
        private set

    /** Read by the audio thread: the playback speed, which decides how long a sample lasts. */
    @Volatile
    internal var speed = 1f

    @Volatile
    private var analyzer: AudioAnalyzer? = null

    private val _available = MutableStateFlow(true)

    /**
     * False while the sound being played is in a format that cannot be analysed (more than
     * two channels, or high resolution). True before anything has played: there is then no
     * reason to think it cannot be.
     */
    val available: StateFlow<Boolean> = _available.asStateFlow()

    fun acquire() {
        wanted = watchers.incrementAndGet() > 0
    }

    fun release() {
        wanted = watchers.decrementAndGet() > 0
    }

    /** Copies the frame being heard at [atNanos] (on the `System.nanoTime` clock) into [into]; false when there is none. */
    fun read(atNanos: Long, into: AnalysisFrame): Boolean = analyzer?.read(atNanos, into) ?: false

    internal fun attach(sampleRate: Int, channels: Int): AudioAnalyzer {
        val created = AudioAnalyzer(sampleRate, channels)
        analyzer = created
        _available.value = true
        return created
    }

    /** The player let go of its analyser. [unreadable] says it did so because it cannot read the format now playing. */
    internal fun detach(unreadable: Boolean) {
        analyzer = null
        if (unreadable) _available.value = false
    }
}
