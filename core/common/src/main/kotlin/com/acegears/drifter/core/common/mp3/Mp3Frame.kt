package com.acegears.drifter.core.common.mp3

/**
 * How finely the granules of one frame are quantised. A frame has a fixed number of bits for
 * all its granules, both channels together; they are spent so that every granule is said
 * with the same step, which makes the error equally large everywhere in the frame and so as
 * small as the bits allow. A quiet channel beside a loud one therefore gets few bits, not half.
 */
internal object Mp3Frame {
    /** The most bits one granule of one channel may take: the stream states the length in twelve bits. */
    const val MAX_PART_BITS = 4095

    /** Quantises [granules] (each has taken its lines) so that their codes take [room] bits at most together. */
    fun fit(granules: Array<Mp3Granule>, room: Int) {
        var low = 0
        var high = 255
        // The finest common step that fits: fewer bits are needed the coarser the step, nearly always.
        while (low < high) {
            val middle = (low + high) / 2
            if (fits(granules, middle, room)) high = middle else low = middle + 1
        }
        // "Nearly always": the step found is tried, and a coarser one taken until one does fit.
        while (!fits(granules, low, room) && low < 255) low++
        if (!fits(granules, low, room)) {
            for (granule in granules) granule.silence()
            return
        }
        // What is left over buys one step finer for as many granules as it reaches.
        var used = 0
        for (granule in granules) used += granule.bits
        for (granule in granules) {
            val before = granule.bits
            val gain = granule.globalGain
            if (before == 0 || gain <= granule.finest || gain == 0) continue
            val finer = granule.code(gain - 1)
            if (finer <= MAX_PART_BITS && used - before + finer <= room) used += finer - before else granule.code(gain)
        }
    }

    private fun fits(granules: Array<Mp3Granule>, gain: Int, room: Int): Boolean {
        var total = 0
        var each = true
        // Every granule is quantised even when the sum is already too large: they are left in step with [gain].
        for (granule in granules) {
            val bits = granule.code(gain)
            if (bits > MAX_PART_BITS) each = false
            total += bits
        }
        return each && total <= room
    }
}
