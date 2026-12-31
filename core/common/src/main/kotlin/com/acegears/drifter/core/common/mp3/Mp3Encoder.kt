package com.acegears.drifter.core.common.mp3

import kotlin.math.roundToInt

/**
 * Drifter's own MP3 encoder: 16-bit sound at 32, 44.1 or 48 kHz, one or two channels, into
 * MPEG-1 audio layer III at a constant bit rate. Written for Drifter from the published
 * format; no other encoder's code is in it.
 *
 * What it does: the standard's filter bank and transform, one quantiser step a granule, the
 * same for all of a frame and as fine as the frame's bits allow, and the Huffman tables that
 * say each stretch in the fewest bits. A sharp start is given the format's short windows, so
 * that its error stays within a few thousandths of a second of it instead of lying over the
 * quiet before it ([Mp3Attack] finds the starts, [Mp3Blocks] says which window each block gets;
 * for that the encoder looks one granule ahead). Two channels are said as their sum and
 * their difference in the frames where that takes fewer bits, as it does wherever the two
 * sides are much alike; a decoder's sides then carry the same error as they would have
 * carried said side by side with that step, and the step can be finer. At the lower bit rates what is too high
 * for most ears to miss is left out (`Mp3Format.highestHertz`). Spare bits of easy frames are
 * kept for hard ones (the format's bit reservoir): each frame is said as exactly for its
 * loudness as the ones before it, as far as what was saved allows. And it weighs the bits by what the ear
 * hears (scale factors) only when asked to. The higher bit rates are where it is at its best.
 *
 * Sound is handed over in any pieces with [encode]; [finish] must be called once at the end.
 */
class Mp3Encoder(
    private val sampleRate: Int,
    private val channels: Int,
    private val bitrateKbps: Int,
    /**
     * How far the error is moved to where a model of hearing says it hides, 0 to 1. Off by
     * default: measured against another decoder, the test sounds came back less exact with
     * it (see [Mp3Hearing]); whether it sounds better can only be judged by ear.
     */
    weighing: Float = 0f,
) {
    private val bands: IntArray
    private val analysis: Array<Mp3Analysis>
    private val granules: Array<Array<Mp3Granule>>
    private val inFrame: Array<Mp3Granule>
    private val pending = ShortArray(Mp3Format.GRANULE * channels)
    private var pendingFrames = 0
    private val input = FloatArray(Mp3Format.GRANULE)
    private val lines = Array(2) { Array(channels) { FloatArray(Mp3Format.GRANULE) } }

    /** The two sides' sum and difference, line by line, for the frames that are tried that way. */
    private val joined = Array(2) { Array(2) { FloatArray(Mp3Format.GRANULE) } }
    private val windows = Array(2) { IntArray(channels) }

    /** Each channel's band samples of the last four granules taken in, oldest first: the one before the frame, its two, and one ahead. */
    private val bandSamples = Array(channels) { Array(4) { FloatArray(Mp3Format.GRANULE) } }

    /** In which thirds of each of those granules a sharp start was found. */
    private val sharp = Array(channels) { IntArray(4) }
    private val attacks = Array(channels) { Mp3Attack() }
    private val lastWindow = IntArray(channels) { Mp3Blocks.NONE }
    private var granulesIn = 0
    private val frameBytes: Int
    private val remainder: Int
    private var carried = 0
    private val heading: Mp3BitWriter
    private val codes: Mp3BitWriter
    private val stream: Mp3Stream
    private var finished = false
    private var framesOut = 0

    /** The step the frames have been said with lately, counted from each frame's own loudness; of no meaning until [settled]. */
    private var steady = 0f
    private var settled = false

    /** How many samples of sound have been handed over. */
    var framesIn = 0L
        private set

    init {
        val refused = refusal(sampleRate, channels, bitrateKbps)
        require(refused == null) { refused ?: "" }
        bands = Mp3Format.longBands(sampleRate)
        analysis = Array(channels) { Mp3Analysis() }
        val kept = Mp3Format.linesKept(sampleRate, bitrateKbps, channels)
        val hearing = if (weighing > 0f) Mp3Hearing(sampleRate, bands, weighing.coerceAtMost(1f).toDouble()) else null
        val shortBands = Mp3Format.shortBands(sampleRate)
        granules = Array(2) { Array(channels) { Mp3Granule(bands, shortBands, kept, hearing) } }
        inFrame = Array(2 * channels) { granules[it / channels][it % channels] }
        frameBytes = Mp3Format.frameBytes(bitrateKbps, sampleRate)
        remainder = Mp3Format.frameRemainder(bitrateKbps, sampleRate)
        heading = Mp3BitWriter(4 + Mp3Format.sideBytes(channels))
        codes = Mp3BitWriter(frameBytes + 1 + Mp3Stream.MAX_RESERVOIR)
        stream = Mp3Stream(frameBytes + 1)
    }

    /** Takes [frames] frames of interleaved 16-bit sound from [pcm] and gives [sink] every whole frame of the file they complete. */
    fun encode(pcm: ShortArray, frames: Int, sink: (ByteArray, Int) -> Unit) {
        check(!finished) { "Nothing can be encoded after finish()" }
        var taken = 0
        while (taken < frames) {
            val now = minOf(Mp3Format.GRANULE - pendingFrames, frames - taken)
            System.arraycopy(pcm, taken * channels, pending, pendingFrames * channels, now * channels)
            pendingFrames += now
            taken += now
            if (pendingFrames == Mp3Format.GRANULE) granule(sink)
        }
        framesIn += frames
    }

    /**
     * Ends the file: the last, partly filled frame is completed with silence, and silence is
     * added until everything handed over has passed through the filters and will be decoded.
     */
    fun finish(sink: (ByteArray, Int) -> Unit) {
        if (finished) return
        finished = true
        // Enough frames for the sound and what a decoder is late by, and as many as a player wants
        // to see before it takes a file for an MP3.
        val wanted = maxOf(((framesIn + DELAY + FRAME_SAMPLES - 1) / FRAME_SAMPLES).toInt(), MIN_FRAMES)
        while (framesOut < wanted) {
            pending.fill(0, pendingFrames * channels, Mp3Format.GRANULE * channels)
            pendingFrames = Mp3Format.GRANULE
            granule(sink)
        }
        stream.finish(sink)
    }

    /** Takes the granule that is waiting through the filter bank; with it the frame before it can be written. */
    private fun granule(sink: (ByteArray, Int) -> Unit) {
        for (channel in 0 until channels) {
            val kept = bandSamples[channel]
            val oldest = kept[0]
            for (i in 0 until 3) {
                kept[i] = kept[i + 1]
                sharp[channel][i] = sharp[channel][i + 1]
            }
            kept[3] = oldest
            for (i in 0 until Mp3Format.GRANULE) input[i] = pending[i * channels + channel] / 32_768f
            analysis[channel].filter(input, oldest)
            sharp[channel][3] = attacks[channel].thirds(oldest)
        }
        pendingFrames = 0
        granulesIn++
        // A frame is its two granules; the one after them says whether its second block must lead in to short windows.
        if (granulesIn >= 3 && granulesIn % 2 == 1) frame(sink)
    }

    /**
     * Whether the block that ends with granule [index] of those kept holds a sharp start. Its
     * three short windows lie over the last third of the granule before and the first two
     * thirds of its own, so every third belongs to one block.
     */
    private fun startsSharply(channel: Int, index: Int): Boolean =
        sharp[channel][index - 1] and 4 != 0 || sharp[channel][index] and 3 != 0

    private fun frame(sink: (ByteArray, Int) -> Unit) {
        // 144 000 * rate / sample rate is not always whole: a byte is added whenever the rest has grown to one.
        carried += remainder
        val padded = carried >= sampleRate
        if (padded) carried -= sampleRate
        val length = frameBytes + if (padded) 1 else 0
        val sideBytes = Mp3Format.sideBytes(channels)
        // Without scale factors every byte after the side information is room for the lines' codes.
        val room = length - 4 - sideBytes

        for (granule in 0 until 2) {
            for (channel in 0 until channels) {
                val window = Mp3Blocks.next(lastWindow[channel], startsSharply(channel, granule + 1), startsSharply(channel, granule + 2))
                lastWindow[channel] = window
                windows[granule][channel] = window
                analysis[channel].transform(bandSamples[channel][granule], bandSamples[channel][granule + 1], window, lines[granule][channel])
            }
        }
        take(lines)
        framesOut++

        // How many bits this frame gets. It may use its own room and what earlier frames left;
        // fewer than would leave more than the next frame can reach back for would be wasted.
        val saved = stream.reservoir
        val most = (saved + room) * 8
        val least = maxOf(0, saved + room - Mp3Stream.MAX_RESERVOIR) * 8
        val level = Mp3Frame.level(inFrame)
        var sumAndDifference = false
        val bits = if (level == null || !settled) {
            minOf(room * 8, most)
        } else {
            // What the frame needs to be said as exactly, for its loudness, as the frames before
            // it. A frame that needs more than its own room draws on what was saved; one that
            // needs less still uses its room, and is said the better for it.
            val step = (steady + level).roundToInt().coerceIn(0, 255)
            var atStep = Mp3Frame.bitsAt(inFrame, step)
            // Two sides whose windows agree can be said as their sum and their difference instead,
            // which a decoder adds and subtracts again: the sides' error is the same for the same
            // step, so whichever takes fewer bits at it is the better way to say this frame.
            if (channels == 2 && windows[0][0] == windows[0][1] && windows[1][0] == windows[1][1]) {
                for (granule in 0 until 2) {
                    val left = lines[granule][0]
                    val right = lines[granule][1]
                    val sum = joined[granule][0]
                    val difference = joined[granule][1]
                    for (i in 0 until Mp3Format.GRANULE) {
                        sum[i] = (left[i] + right[i]) * HALF_ROOT
                        difference[i] = (left[i] - right[i]) * HALF_ROOT
                    }
                }
                take(joined)
                val joinedAtStep = Mp3Frame.bitsAt(inFrame, step)
                if (joinedAtStep < atStep) {
                    sumAndDifference = true
                    atStep = joinedAtStep
                } else {
                    take(lines)
                }
            }
            val need = maxOf(atStep, room * 8)
            // Something is kept in hand for the frames that need it: each frame saves a quarter of
            // what is missing from the reserve, never more than a fifth of what it would use.
            val toReserve = (saved - RESERVE) * 8 / 4
            maxOf(need + toReserve, need * 8 / 10).coerceIn(least, most)
        }
        Mp3Frame.fit(inFrame, bits)
        val used = Mp3Frame.step(inFrame)
        if (used >= 0 && level != null) {
            steady = if (settled) steady + FOLLOW * (used - level - steady) else used - level
            settled = true
        }
        for (granule in 0 until 2) for (channel in 0 until channels) granules[granule][channel].sign()

        heading.reset()
        // The heading: sync, MPEG-1, layer III, no checksum; rate, sample rate, padding; mode; "original".
        heading.put(0x7FF, 11)
        heading.put(3, 2)
        heading.put(1, 2)
        heading.put(1, 1)
        heading.put(Mp3Format.bitrateIndex(bitrateKbps), 4)
        heading.put(Mp3Format.rateIndex(sampleRate), 2)
        heading.put(if (padded) 1 else 0, 1)
        heading.put(0, 1)
        // One channel, or two that may be said as sum and difference; then whether this frame's are.
        // Every frame of a file says the same of its channels, whichever way it is said itself.
        heading.put(if (channels == 1) 3 else 1, 2)
        heading.put(if (sumAndDifference) 2 else 0, 2)
        heading.put(0, 1)
        heading.put(1, 1)
        heading.put(0, 2)
        // The side information: how many bytes before this frame its codes begin; nothing is shared between granules.
        heading.put(saved, 9)
        heading.put(0, if (channels == 1) 5 else 3)
        heading.put(0, 4 * channels)
        for (granule in 0 until 2) for (channel in 0 until channels) granules[granule][channel].writeSide(heading)
        codes.reset()
        for (granule in 0 until 2) for (channel in 0 until channels) granules[granule][channel].writeCodes(codes)
        stream.add(heading.bytes, 4 + sideBytes, room, codes.bytes, (codes.bitCount + 7) / 8, sink)
    }

    /** Hands the frame's four (or two) sets of lines to its granules, each with its window. */
    private fun take(from: Array<Array<FloatArray>>) {
        for (granule in 0 until 2) for (channel in 0 until channels) granules[granule][channel].take(from[granule][channel], windows[granule][channel])
        for (channel in 0 until channels) {
            // Where a frame holds a sharp start, a first half quieter than the second is said for its own loudness, not the start's.
            val first = granules[0][channel]
            val second = granules[1][channel]
            val before = first.level()
            val after = second.level()
            first.lead = if ((first.window == Mp3Blocks.SHORT || second.window == Mp3Blocks.SHORT) && before != null && after != null) {
                // (Lines of short windows are larger for the same sound, by what their coarser step makes up for.)
                val firstShort = if (first.window == Mp3Blocks.SHORT) Mp3Granule.SHORT_STEP else 0
                val secondShort = if (second.window == Mp3Blocks.SHORT) Mp3Granule.SHORT_STEP else 0
                (after - secondShort - (before - firstShort) - LEAD_SHORT_OF).roundToInt().coerceIn(0, MOST_LEAD)
            } else {
                0
            }
            second.lead = 0
        }
    }

    companion object {
        /** Samples in a frame of the file, a channel. */
        const val FRAME_SAMPLES = 1152

        /**
         * How many samples later a decoder gives the sound than it was handed over: the filters'
         * run-in, 528 samples here and 529 in a decoder (measured against ffmpeg's).
         */
        const val DELAY = 1057

        /** The fewest frames a file is given: players look for several in a row (ffmpeg two, Android four) before they take a file for an MP3. */
        const val MIN_FRAMES = 4

        /** The saved bytes the rate aims to keep in hand: all that can be kept, since what is over could only be spent at once. */
        private const val RESERVE = Mp3Stream.MAX_RESERVOIR

        /** How many steps short of its own loudness the quiet before a sharp start is said: it need not be as exact as the start, only not lost. */
        private const val LEAD_SHORT_OF = 4

        /** The most steps finer the granule before a sharp start is said than the start: 45 dB. */
        private const val MOST_LEAD = 30

        /** Half the root of two: what a sum and a difference of two sides are scaled by, so that they are as loud as the sides. */
        private const val HALF_ROOT = 0.70710678f

        /** How fast the steady step follows the step used: a tenth of the way each frame. */
        private const val FOLLOW = 0.1f

        /** The bit rates offered for a file, in kilobits a second. Lower ones exist in the format and are where this encoder is weakest. */
        val OFFERED_KBPS = intArrayOf(128, 160, 192, 224, 256, 320)

        /** Why a sound cannot be made into an MP3 file by this encoder, in words; null when it can. */
        fun refusal(sampleRate: Int, channels: Int, bitrateKbps: Int): String? = when {
            Mp3Format.rateIndex(sampleRate) < 0 ->
                "MP3 files can be made from sound at 32, 44.1 or 48 kHz. This sound is at ${kilohertz(sampleRate)} kHz."
            channels != 1 && channels != 2 -> "MP3 files hold one or two channels. This sound has $channels."
            Mp3Format.bitrateIndex(bitrateKbps) < 0 -> "MP3 files are made at 32 to 320 kbit/s, in the format's own steps. $bitrateKbps is not one of them."
            else -> null
        }

        private fun kilohertz(sampleRate: Int): String {
            val text = (sampleRate / 1000.0).toString()
            return if (text.endsWith(".0")) text.dropLast(2) else text
        }
    }
}
