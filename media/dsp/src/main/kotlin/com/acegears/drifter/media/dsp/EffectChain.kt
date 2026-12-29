package com.acegears.drifter.media.dsp

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.tanh

/** The ten graphic-equaliser bands, one octave apart. */
object EqBands {
    val FREQUENCIES: List<Double> = listOf(31.0, 62.0, 125.0, 250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0, 16_000.0)
    val COUNT: Int = FREQUENCIES.size

    /** Q for one-octave-wide bands. */
    const val Q = 1.41
    const val MAX_GAIN_DB = 12f
    const val BASS_SHELF_HZ = 100.0
    const val TREBLE_SHELF_HZ = 10_000.0
}

/**
 * Everything the listener can set in the audio-enhancement screen. Immutable; a changed
 * setting is a new instance handed to [EffectChain.configure].
 */
data class EffectSettings(
    val enabled: Boolean = false,
    val bandGainsDb: List<Float> = List(EqBands.COUNT) { 0f },
    val preampDb: Float = 0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    /** -1 is full left, +1 full right. */
    val balance: Float = 0f,
    val mono: Boolean = false,
    /** 0 is mono, 1 unchanged, 2 the widest. */
    val stereoWidth: Float = 1f,
    /** Soft clipping that keeps boosted audio below full scale. */
    val limiter: Boolean = true,
) {
    /** The same settings with every value forced into its allowed range. */
    fun normalized(): EffectSettings {
        val max = EqBands.MAX_GAIN_DB
        return copy(
            bandGainsDb = List(EqBands.COUNT) { index -> (bandGainsDb.getOrNull(index) ?: 0f).coerceIn(-max, max) },
            preampDb = preampDb.coerceIn(-max, max),
            bassDb = bassDb.coerceIn(-max, max),
            trebleDb = trebleDb.coerceIn(-max, max),
            balance = balance.coerceIn(-1f, 1f),
            stereoWidth = stereoWidth.coerceIn(0f, 2f),
        )
    }

    fun encode(): String = listOf(
        VERSION,
        if (enabled) "1" else "0",
        bandGainsDb.joinToString(","),
        preampDb, bassDb, trebleDb, balance,
        if (mono) "1" else "0",
        stereoWidth,
        if (limiter) "1" else "0",
    ).joinToString(";")

    companion object {
        private const val VERSION = "fx1"

        /** Lenient: anything unreadable gives the defaults. Values are clamped. */
        fun decode(text: String): EffectSettings {
            val parts = text.split(';')
            if (parts.size != 10 || parts[0] != VERSION) return EffectSettings()
            val gains = parts[2].split(',').map { it.toFloatOrNull() ?: 0f }
            return EffectSettings(
                enabled = parts[1] == "1",
                bandGainsDb = gains,
                preampDb = parts[3].toFloatOrNull() ?: 0f,
                bassDb = parts[4].toFloatOrNull() ?: 0f,
                trebleDb = parts[5].toFloatOrNull() ?: 0f,
                balance = parts[6].toFloatOrNull() ?: 0f,
                mono = parts[7] == "1",
                stereoWidth = parts[8].toFloatOrNull() ?: 1f,
                limiter = parts[9] == "1",
            ).normalized()
        }
    }
}

/**
 * The software audio-enhancement chain: preamp → 10-band equaliser → bass and treble shelves
 * → mono / stereo width → balance → limiter. It runs on plain float samples, so it sounds the
 * same on every device and needs no hardware effect support.
 *
 * Not thread-safe: call [configure], [process] and [reset] from the audio thread.
 */
class EffectChain(private val sampleRate: Int, private val channels: Int) {

    private val bands = List(EqBands.COUNT) { BiquadStage(channels) }
    private val bass = BiquadStage(channels)
    private val treble = BiquadStage(channels)
    private var stages: List<BiquadStage> = emptyList()

    private var active = false
    private var preGain = 1.0
    private var leftGain = 1.0
    private var rightGain = 1.0
    private var mono = false
    private var width = 1.0
    private var limiter = false

    fun configure(settings: EffectSettings) {
        val s = settings.normalized()
        // Filters too close to half the sample rate are unstable or meaningless; leave them out.
        val usable = sampleRate * 0.45
        s.bandGainsDb.forEachIndexed { index, gain ->
            val frequency = EqBands.FREQUENCIES[index]
            bands[index].coefficients = if (abs(gain) >= MIN_GAIN_DB && frequency < usable) {
                BiquadDesign.peaking(sampleRate, frequency, gain.toDouble(), EqBands.Q)
            } else {
                null
            }
        }
        bass.coefficients = if (abs(s.bassDb) >= MIN_GAIN_DB && EqBands.BASS_SHELF_HZ < usable) {
            BiquadDesign.lowShelf(sampleRate, EqBands.BASS_SHELF_HZ, s.bassDb.toDouble())
        } else {
            null
        }
        treble.coefficients = if (abs(s.trebleDb) >= MIN_GAIN_DB && EqBands.TREBLE_SHELF_HZ < usable) {
            BiquadDesign.highShelf(sampleRate, EqBands.TREBLE_SHELF_HZ, s.trebleDb.toDouble())
        } else {
            null
        }
        stages = (bands + bass + treble).filter { it.coefficients != null }

        preGain = if (abs(s.preampDb) >= MIN_GAIN_DB) 10.0.pow(s.preampDb / 20.0) else 1.0
        leftGain = if (s.balance > 0f) 1.0 - s.balance else 1.0
        rightGain = if (s.balance < 0f) 1.0 + s.balance else 1.0
        mono = s.mono
        width = s.stereoWidth.toDouble()
        limiter = s.limiter
        active = s.enabled
    }

    /** Processes [frameCount] interleaved frames in place. */
    fun process(samples: FloatArray, frameCount: Int) {
        if (!active) return
        val stereo = channels == 2
        var index = 0
        repeat(frameCount) {
            var left = samples[index] * preGain
            var right = if (stereo) samples[index + 1] * preGain else 0.0
            for (stage in stages) {
                left = stage.process(left, 0)
                if (stereo) right = stage.process(right, 1)
            }
            if (stereo) {
                if (mono || width != 1.0) {
                    val mid = (left + right) / 2
                    val side = if (mono) 0.0 else (left - right) / 2 * width
                    left = mid + side
                    right = mid - side
                }
                left *= leftGain
                right *= rightGain
            }
            if (limiter) {
                left = softClip(left)
                right = softClip(right)
            }
            samples[index] = left.toFloat()
            if (stereo) samples[index + 1] = right.toFloat()
            index += channels
        }
    }

    /** Forgets filter history. Call after a seek or when playback restarts. */
    fun reset() {
        bands.forEach { it.reset() }
        bass.reset()
        treble.reset()
    }

    /**
     * Identity up to [KNEE]; above it the signal bends smoothly towards, and never reaches,
     * full scale. Quiet audio is untouched bit for bit.
     */
    private fun softClip(x: Double): Double {
        val magnitude = abs(x)
        if (magnitude <= KNEE) return x
        val shaped = KNEE + (1 - KNEE) * tanh((magnitude - KNEE) / (1 - KNEE))
        // tanh rounds to exactly 1.0 for very loud input; stay strictly inside full scale.
        val bounded = if (shaped > CEILING) CEILING else shaped
        return if (x < 0) -bounded else bounded
    }

    private companion object {
        const val MIN_GAIN_DB = 0.05f
        const val KNEE = 0.8
        const val CEILING = 0.9999
    }
}

data class EqPreset(val name: String, val gainsDb: List<Float>) {
    fun encode(): String = name.replace(SEPARATOR, ' ') + SEPARATOR + gainsDb.joinToString(",")

    companion object {
        private const val SEPARATOR = '\u001F'

        fun decode(text: String): EqPreset? {
            val cut = text.lastIndexOf(SEPARATOR)
            if (cut <= 0) return null
            val gains = text.substring(cut + 1).split(',').mapNotNull { it.toFloatOrNull() }
            if (gains.size != EqBands.COUNT) return null
            return EqPreset(text.substring(0, cut), gains)
        }
    }
}

object EqPresets {
    val builtIn: List<EqPreset> = listOf(
        EqPreset("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Bass boost", listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Treble boost", listOf(0f, 0f, 0f, 0f, 0f, 0f, 2f, 4f, 5f, 6f)),
        EqPreset("Vocal", listOf(-2f, -2f, -1f, 1f, 3f, 4f, 4f, 2f, 0f, -1f)),
        EqPreset("Rock", listOf(4f, 3f, 2f, 0f, -1f, -1f, 1f, 3f, 4f, 4f)),
        EqPreset("Pop", listOf(-1f, 0f, 2f, 3f, 4f, 3f, 1f, 0f, -1f, -1f)),
        EqPreset("Jazz", listOf(3f, 2f, 1f, 2f, -1f, -1f, 0f, 1f, 2f, 3f)),
        EqPreset("Classical", listOf(3f, 2f, 1f, 0f, 0f, 0f, -1f, -1f, 2f, 3f)),
        EqPreset("Electronic", listOf(5f, 4f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f)),
        EqPreset("Acoustic", listOf(3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 2f, 1f)),
        EqPreset("Loudness", listOf(5f, 4f, 2f, 0f, -1f, -1f, 0f, 2f, 4f, 5f)),
    )
}
