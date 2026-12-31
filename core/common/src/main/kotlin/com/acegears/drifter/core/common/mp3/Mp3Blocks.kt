package com.acegears.drifter.core.common.mp3

/**
 * Which window each block of a channel is transformed with. A long window says a steady sound
 * in the fewest bits, but the error of a block is spread over all of it: before a sharp start
 * it would be heard where nothing was yet. Such a block is given three short windows in a row,
 * and the format wants the block before it to lead in and the block after it to lead out.
 */
internal object Mp3Blocks {
    const val LONG = 0
    const val START = 1
    const val SHORT = 2
    const val STOP = 3

    /** What [next] is told for the first block of a channel: nothing came before it. */
    const val NONE = -1

    /**
     * The window of a block, given the window of the block before it ([last]), whether this
     * block holds a sharp start ([wants]) and whether the block after it does ([nextWants]).
     */
    fun next(last: Int, wants: Boolean, nextWants: Boolean): Int = when (last) {
        // After a block that led in, or a short one, comes a short one or the one that leads back;
        // and one that leads back cannot lead in, so a block between two sharp starts stays short.
        START, SHORT -> if (wants || nextWants) SHORT else STOP
        // Nothing is before the first block for a short one to disagree with.
        NONE -> if (wants) SHORT else if (nextWants) START else LONG
        else -> if (nextWants) START else LONG
    }
}
