package com.acegears.drifter.core.common.mp3

/**
 * Finds sharp starts in one channel's sound, granule by granule, from the filter bank's
 * samples. The rule is Drifter's own. A granule is looked at in thirds (six samples of each
 * band, 192 samples of sound, about four thousandths of a second). A third holds a sharp
 * start when it is twice as loud as the third before it and several times as loud as the
 * loudest of the six thirds before that one. The loudest, not their average: a low tone or
 * two tones that beat are loud and quiet by turns, and a third that is only as loud as the
 * sound was a moment ago starts nothing. The third just before is left out of that, because
 * a start is seldom in one third alone: the filters spread it, and its first part would hide
 * the rest. The same is asked of the sound above the lowest two bands alone, where a click or
 * a cymbal is that a loud bass would hide in the sum, as long as it is not far below
 * everything that was there.
 */
internal class Mp3Attack {
    private val whole = FloatArray(MEMORY)
    private val upper = FloatArray(MEMORY)
    private var at = 0

    /** Takes a granule's band samples and says in which of its three thirds a sharp start is: bit 0 the first. */
    fun thirds(bands: FloatArray): Int {
        var found = 0
        for (third in 0 until 3) {
            var all = 0f
            var high = 0f
            for (band in 0 until 32) {
                var sum = 0f
                val from = band * 18 + third * 6
                for (i in from until from + 6) sum += bands[i] * bands[i]
                all += sum
                if (band >= FIRST_UPPER) high += sum
            }
            // The newest third kept is the one just before this one; the loudest is looked for among the others.
            val newest = (at + MEMORY - 1) % MEMORY
            var allBefore = 0f
            var highBefore = 0f
            for (i in 0 until MEMORY) {
                if (i == newest) continue
                if (whole[i] > allBefore) allBefore = whole[i]
                if (upper[i] > highBefore) highBefore = upper[i]
            }
            val louder = all > FLOOR && all > STEP * whole[newest] && all > RISE * allBefore
            val brighter = high > FLOOR && high > STEP * upper[newest] && high > RISE * highBefore && high > HEARD * maxOf(allBefore, whole[newest])
            if (louder || brighter) found = found or (1 shl third)
            whole[at] = all
            upper[at] = high
            at = (at + 1) % MEMORY
        }
        return found
    }

    private companion object {
        /** How many thirds are kept: the one before, and six more that a third is set against (26 ms at 44.1 kHz). */
        const val MEMORY = 7

        /** How many times as loud as the loudest of those six a third must be. */
        const val RISE = 6f

        /** And how many times as loud as the third just before it: a sound that has stopped rising has started. */
        const val STEP = 2f

        /** The first band of "the upper sound": the lowest two (to about 1.4 kHz) are left out. */
        const val FIRST_UPPER = 2

        /** A start in the upper sound counts only if it is no further than this below all that was there (17 dB). */
        const val HEARD = 0.02f

        /** A third quieter than this (about 83 dB below full scale) starts nothing worth short windows. */
        const val FLOOR = 1e-6f
    }
}
