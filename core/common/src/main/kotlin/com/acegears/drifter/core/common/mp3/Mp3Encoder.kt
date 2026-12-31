package com.acegears.drifter.core.common.mp3

/**
 * Drifter's own MP3 encoder: 16-bit sound at 32, 44.1 or 48 kHz, one or two channels, into
 * MPEG-1 audio layer III at a constant bit rate. Written for Drifter from the published
 * format; no other encoder's code is in it.
 *
 * What it does: the standard's filter bank and transform (long blocks), one quantiser step a
 * granule, the same for all of a frame and as fine as the frame's bits allow, and the Huffman
 * tables that say each stretch in the fewest bits. What it does not do: weigh the bits by what the ear hears
 * (no scale factors), short blocks for sharp attacks, joint stereo, or carry spare bits from
 * an easy frame to a hard one. The higher bit rates are where it is at its best.
 *
 * Sound is handed over in any pieces with [encode]; [finish] must be called once at the end.
 */
class Mp3Encoder(private val sampleRate: Int, private val channels: Int, private val bitrateKbps: Int) {
    private val bands: IntArray
    private val analysis: Array<Mp3Analysis>
    private val granules: Array<Array<Mp3Granule>>
    private val inFrame: Array<Mp3Granule>
    private val pending = ShortArray(FRAME_SAMPLES * channels)
    private var pendingFrames = 0
    private val input = FloatArray(Mp3Format.GRANULE)
    private val lines = Array(2) { Array(channels) { FloatArray(Mp3Format.GRANULE) } }
    private val frameBytes: Int
    private val remainder: Int
    private var carried = 0
    private val out: Mp3BitWriter
    private var finished = false

    /** How many samples of sound have been handed over. */
    var framesIn = 0L
        private set

    init {
        val refused = refusal(sampleRate, channels, bitrateKbps)
        require(refused == null) { refused ?: "" }
        bands = Mp3Format.longBands(sampleRate)
        analysis = Array(channels) { Mp3Analysis() }
        granules = Array(2) { Array(channels) { Mp3Granule(bands) } }
        inFrame = Array(2 * channels) { granules[it / channels][it % channels] }
        frameBytes = Mp3Format.frameBytes(bitrateKbps, sampleRate)
        remainder = Mp3Format.frameRemainder(bitrateKbps, sampleRate)
        out = Mp3BitWriter(frameBytes + 1)
    }

    /** Takes [frames] frames of interleaved 16-bit sound from [pcm] and gives [sink] every whole frame of the file they complete. */
    fun encode(pcm: ShortArray, frames: Int, sink: (ByteArray, Int) -> Unit) {
        check(!finished) { "Nothing can be encoded after finish()" }
        var taken = 0
        while (taken < frames) {
            val now = minOf(FRAME_SAMPLES - pendingFrames, frames - taken)
            System.arraycopy(pcm, taken * channels, pending, pendingFrames * channels, now * channels)
            pendingFrames += now
            taken += now
            if (pendingFrames == FRAME_SAMPLES) frame(sink)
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
        var owed = DELAY
        while (pendingFrames > 0 || owed > 0) {
            val silence = FRAME_SAMPLES - pendingFrames
            pending.fill(0, pendingFrames * channels, FRAME_SAMPLES * channels)
            pendingFrames = FRAME_SAMPLES
            owed -= silence
            frame(sink)
        }
    }

    private fun frame(sink: (ByteArray, Int) -> Unit) {
        // 144 000 * rate / sample rate is not always whole: a byte is added whenever the rest has grown to one.
        carried += remainder
        val padded = carried >= sampleRate
        if (padded) carried -= sampleRate
        val length = frameBytes + if (padded) 1 else 0
        val sideBytes = Mp3Format.sideBytes(channels)
        // Without scale factors every bit after the side information is for the lines.
        val room = (length - 4 - sideBytes) * 8

        for (granule in 0 until 2) {
            for (channel in 0 until channels) {
                val from = granule * Mp3Format.GRANULE
                for (i in 0 until Mp3Format.GRANULE) input[i] = pending[(from + i) * channels + channel] / 32_768f
                val spectrum = lines[granule][channel]
                analysis[channel].granule(input, spectrum)
                granules[granule][channel].take(spectrum)
            }
        }
        pendingFrames = 0
        Mp3Frame.fit(inFrame, room)
        for (granule in 0 until 2) for (channel in 0 until channels) granules[granule][channel].sign(lines[granule][channel])

        out.reset()
        // The heading: sync, MPEG-1, layer III, no checksum; rate, sample rate, padding; mode; "original".
        out.put(0x7FF, 11)
        out.put(3, 2)
        out.put(1, 2)
        out.put(1, 1)
        out.put(Mp3Format.bitrateIndex(bitrateKbps), 4)
        out.put(Mp3Format.rateIndex(sampleRate), 2)
        out.put(if (padded) 1 else 0, 1)
        out.put(0, 1)
        out.put(if (channels == 1) 3 else 0, 2)
        out.put(0, 2)
        out.put(0, 1)
        out.put(1, 1)
        out.put(0, 2)
        // The side information: this frame's codes begin in this frame; nothing is shared between granules.
        out.put(0, 9)
        out.put(0, if (channels == 1) 5 else 3)
        out.put(0, 4 * channels)
        for (granule in 0 until 2) for (channel in 0 until channels) granules[granule][channel].writeSide(out)
        for (granule in 0 until 2) for (channel in 0 until channels) granules[granule][channel].writeCodes(out)
        // What is left of the frame stays nothing.
        sink(out.bytes, length)
    }

    companion object {
        /** Samples in a frame of the file, a channel. */
        const val FRAME_SAMPLES = 1152

        /**
         * How many samples later a decoder gives the sound than it was handed over: the filters'
         * run-in, 528 samples here and 529 in a decoder (measured against ffmpeg's).
         */
        const val DELAY = 1057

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
