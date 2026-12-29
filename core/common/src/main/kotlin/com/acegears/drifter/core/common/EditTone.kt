package com.acegears.drifter.core.common

import com.acegears.drifter.media.dsp.EffectSettings
import com.acegears.drifter.media.dsp.EqBands
import com.acegears.drifter.media.dsp.EqPresets
import kotlin.math.abs
import kotlin.math.roundToInt

/** How an edit's equalizer is spoken of on screen. */
object EditTone {
    /** The ten bands by the pitch at their middle. */
    val BAND_NAMES: List<String> = EqBands.FREQUENCIES.map { hertz ->
        if (hertz >= 1_000) "${(hertz / 1_000).roundToInt()} kHz" else "${hertz.roundToInt()} Hz"
    }

    /** "+3 dB", "-1.5 dB", or "No change". */
    fun gain(decibels: Float): String {
        if (decibels == 0f) return "No change"
        val size = abs(decibels)
        val number = if (size == size.roundToInt().toFloat()) size.roundToInt().toString() else ((size * 10).roundToInt() / 10f).toString()
        return (if (decibels > 0) "+" else "-") + number + " dB"
    }

    /**
     * What the tone does, in a sentence: the name of the equalizer setting it equals, or its
     * bands, bass, treble and level one by one. Null when there is no tone.
     */
    fun inWords(tone: EffectSettings): String? {
        if (!tone.enabled) return null
        val onlyBands = tone.bassDb == 0f && tone.trebleDb == 0f && tone.preampDb == 0f
        val preset = if (onlyBands) EqPresets.builtIn.firstOrNull { it.gainsDb == tone.bandGainsDb } else null
        if (preset != null) return "Equalizer: ${preset.name}."
        val parts = ArrayList<String>()
        tone.bandGainsDb.forEachIndexed { index, decibels -> if (decibels != 0f) parts += "${BAND_NAMES[index]} ${gain(decibels)}" }
        if (tone.bassDb != 0f) parts += "bass ${gain(tone.bassDb)}"
        if (tone.trebleDb != 0f) parts += "treble ${gain(tone.trebleDb)}"
        if (tone.preampDb != 0f) parts += "level ${gain(tone.preampDb)}"
        return "Equalizer: ${parts.joinToString(", ")}."
    }
}
