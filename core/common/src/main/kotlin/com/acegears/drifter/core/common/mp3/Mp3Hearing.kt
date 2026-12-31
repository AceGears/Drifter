package com.acegears.drifter.core.common.mp3

import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A small model of hearing, enough to say where in the spectrum a granule's error matters.
 * A quantiser with one step everywhere makes the same error on every line; the ear does not
 * hear it the same everywhere: a loud sound hides error at its own pitch and near it, more
 * above than below, and nothing below the quietest sound an ear picks up is heard at all.
 * From a granule's lines this works out, band by band, how much error can hide, and from
 * that the format's "scale factors": how much each band is amplified before it is quantised,
 * so that its error is that much smaller than where most can hide.
 *
 * The model is the textbook's, in its plainest form (one masking curve for tones and noise
 * alike, the bands of the format taken for the ear's own), and it is Drifter's own code.
 *
 * **It is not used unless asked for** ([Mp3Encoder]'s `weighing`). Decoded by ffmpeg and set
 * against the sounds that went in, the test sounds came back less exact with it than
 * without: on average over them as a whole, band by band and in the worst band, at every
 * strength tried, and a music-like sound at every bit rate (a few single figures were
 * higher: a lone tone at 320 kbit/s, the worst band of noise). That is what such a model is
 * expected to do to those figures, and the case for it is that it sounds better all the
 * same; but that can only be judged by ear, and nobody has listened. [shape] is how far the error is moved towards what the model
 * says, from 0 (not at all) to 1 (all the way).
 */
internal class Mp3Hearing(sampleRate: Int, private val bands: IntArray, private val shape: Double) {
    private val pitch = DoubleArray(BANDS)
    private val quiet = DoubleArray(BANDS)
    private val energy = DoubleArray(BANDS)
    private val allowed = DoubleArray(BANDS)

    init {
        for (band in 0 until BANDS) {
            // A line is 1/1152 of the sample rate wide; the band's middle stands for it.
            val hertz = (bands[band] + bands[band + 1]) / 2.0 * sampleRate / (2 * Mp3Format.GRANULE)
            pitch[band] = bark(hertz)
            // As the sum of the squares of a band's lines: full scale is taken for 96 dB of
            // sound pressure, and a sound's lines sum to 3 dB over its level.
            quiet[band] = quietDb(hertz) - 96.0 + 3.0
        }
    }

    /**
     * Fills [factors] with the scale factor of each of the 21 bands that have one, for a
     * granule's [lines] of which the first [kept] are said. Returns whether the format's
     * built-in emphasis of the upper bands is to be switched on (its amounts, [EMPHASIS],
     * then count on top of the factors).
     */
    fun factors(lines: FloatArray, kept: Int, factors: IntArray): Boolean {
        factors.fill(0)
        var any = false
        for (band in 0 until BANDS) {
            val to = minOf(bands[band + 1], kept)
            var sum = 0.0
            for (i in bands[band] until to) sum += lines[i].toDouble() * lines[i]
            energy[band] = if (sum > 0.0) 10 * log10(sum) else NOTHING
            if (sum > 0.0) any = true
        }
        if (!any) return false
        // How much error can hide in each band, a line: what the loudest sound near it hides,
        // or what no ear hears there, whichever is more.
        var most = NOTHING
        for (band in 0 until BANDS) {
            val width = minOf(bands[band + 1], kept) - bands[band]
            if (width <= 0) {
                allowed[band] = NOTHING
                continue
            }
            var hidden = NOTHING
            for (other in 0 until BANDS) {
                if (energy[other] <= NOTHING) continue
                val away = pitch[band] - pitch[other]
                val reach = energy[other] - if (away >= 0) UP_DB_PER_BARK * away else DOWN_DB_PER_BARK * -away
                if (reach > hidden) hidden = reach
            }
            allowed[band] = maxOf(hidden - UNDER_THE_SOUND_DB, quiet[band]) - 10 * log10(width.toDouble())
            // The measure is the band in which most can hide, among those that have a factor and something to be heard.
            if (band < FACTORS && energy[band] >= quiet[band] && allowed[band] > most) most = allowed[band]
        }
        if (most <= NOTHING) return false
        // Each band is amplified by how much less can hide in it than where most can; a band
        // with nothing in it that could be heard is left alone.
        var emphasis = false
        for (band in 0 until FACTORS) {
            val wanted = if (allowed[band] <= NOTHING || energy[band] < quiet[band]) 0 else (shape * (most - allowed[band]) / DB_PER_FACTOR).roundToInt()
            factors[band] = wanted
            if (band >= FIRST_UPPER && wanted > UPPER_LIMIT) emphasis = true
        }
        for (band in 0 until FACTORS) {
            val limit = if (band < FIRST_UPPER) LOWER_LIMIT else UPPER_LIMIT
            factors[band] = (factors[band] - if (emphasis) EMPHASIS[band] else 0).coerceIn(0, limit)
        }
        return emphasis
    }

    companion object {
        /** Bands of a long block: 21 have a scale factor, the last has none. */
        const val BANDS = 22
        const val FACTORS = 21

        /** The lower eleven bands' factors are said in up to four bits, the upper ten's in up to three. */
        const val FIRST_UPPER = 11
        const val LOWER_LIMIT = 15
        const val UPPER_LIMIT = 7

        /** What the format's emphasis adds to each band's factor when it is switched on. */
        val EMPHASIS = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 3, 3, 3, 2)

        /** One factor makes a band's values the root of two larger; the error of this quantiser then falls by this much. */
        const val DB_PER_FACTOR = 2.26

        /** A sound hides error at its own pitch this far below itself. */
        const val UNDER_THE_SOUND_DB = 18.0

        /** How fast what a sound hides falls off above its pitch and below it, for each Bark. */
        const val UP_DB_PER_BARK = 10.0
        const val DOWN_DB_PER_BARK = 25.0

        private const val NOTHING = -400.0

        /** Pitch as the ear spaces it (Zwicker's Bark scale, in Traunmüller's and Zwicker's well-known closed form). */
        fun bark(hertz: Double): Double = 13 * atan(0.00076 * hertz) + 3.5 * atan((hertz / 7_500).pow(2))

        /** The quietest tone a young ear hears at a pitch, in decibels of sound pressure (Terhardt's formula). */
        fun quietDb(hertz: Double): Double {
            val k = maxOf(hertz, 20.0) / 1_000
            return 3.64 * k.pow(-0.8) - 6.5 * exp(-0.6 * (k - 3.3).pow(2)) + 0.001 * k.pow(4)
        }
    }
}
