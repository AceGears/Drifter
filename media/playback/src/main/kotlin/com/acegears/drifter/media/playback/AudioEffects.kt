package com.acegears.drifter.media.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import com.acegears.drifter.media.dsp.EffectChain
import com.acegears.drifter.media.dsp.EffectSettings
import com.acegears.drifter.media.dsp.EqPreset
import java.nio.ByteBuffer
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
 * Runs [EffectChain] inside ExoPlayer's audio pipeline. It handles 16-bit PCM in mono or
 * stereo; any other format passes through untouched (the processor reports itself inactive),
 * so surround and high-resolution output keep playing, without effects.
 */
internal class EffectsAudioProcessor(private val controller: AudioEffectsController) : BaseAudioProcessor() {

    private var chain: EffectChain? = null
    private var applied: EffectSettings? = null
    private var channels = 2
    private var scratch = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount in 1..2
        if (!supported) {
            chain = null
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channels = inputAudioFormat.channelCount
        chain = EffectChain(inputAudioFormat.sampleRate, channels)
        applied = null
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val byteCount = inputBuffer.remaining()
        if (byteCount == 0) return
        val output = replaceOutputBuffer(byteCount)
        val settings = controller.current
        val effects = chain
        if (effects == null || !settings.enabled) {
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
        for (i in 0 until sampleCount) {
            output.putShort((scratch[i] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
        }
        output.flip()
    }

    override fun onFlush() {
        chain?.reset()
    }

    override fun onReset() {
        chain = null
        applied = null
    }
}
