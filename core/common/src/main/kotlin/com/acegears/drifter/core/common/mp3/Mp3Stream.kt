package com.acegears.drifter.core.common.mp3

/**
 * Puts the frames of a file together. A frame is a heading with its side information at a
 * fixed place, and room after it for codes; but the codes of all frames are one unbroken
 * run of bytes that is poured into those rooms in order, so a frame's codes may begin in
 * the room of the frames before it. What a frame leaves unused of its room is there for the
 * next ones: the format's "bit reservoir", 511 bytes at most, because a frame says how far
 * back its codes begin in nine bits. A frame can only be written out once the codes that
 * fill its room are known, which is usually one or two frames later.
 */
internal class Mp3Stream(maxFrameBytes: Int) {
    /** Bytes of room in the frames so far that no codes have been poured into yet. */
    var reservoir = 0
        private set

    private var codes = ByteArray(8192)
    private var from = 0
    private var to = 0
    private val headings = ArrayDeque<ByteArray>()
    private val rooms = ArrayDeque<Int>()
    private val frame = ByteArray(maxFrameBytes)

    /**
     * Adds a frame: its [heading] (with the side information, which must already say that
     * its codes begin [reservoir] bytes back), the [room] it has for codes and its own
     * [data], which may be as long as the reservoir and the room together. Frames that are
     * now complete are given to [sink].
     */
    fun add(heading: ByteArray, headingBytes: Int, room: Int, data: ByteArray, dataBytes: Int, sink: (ByteArray, Int) -> Unit) {
        require(dataBytes <= reservoir + room) { "A frame's codes are longer than the room there is" }
        append(data, dataBytes)
        var left = reservoir + room - dataBytes
        // More than the next frame could reach back for is filled with nothing; decoders pass over it.
        if (left > MAX_RESERVOIR) {
            appendZeros(left - MAX_RESERVOIR)
            left = MAX_RESERVOIR
        }
        reservoir = left
        headings.addLast(heading.copyOf(headingBytes))
        rooms.addLast(room)
        write(sink)
    }

    /** Fills what room is left with nothing and writes the last frames out. */
    fun finish(sink: (ByteArray, Int) -> Unit) {
        appendZeros(reservoir)
        reservoir = 0
        write(sink)
    }

    private fun write(sink: (ByteArray, Int) -> Unit) {
        while (headings.isNotEmpty() && to - from >= rooms.first()) {
            val heading = headings.removeFirst()
            val room = rooms.removeFirst()
            System.arraycopy(heading, 0, frame, 0, heading.size)
            System.arraycopy(codes, from, frame, heading.size, room)
            from += room
            sink(frame, heading.size + room)
        }
    }

    private fun append(data: ByteArray, count: Int) {
        makeRoom(count)
        System.arraycopy(data, 0, codes, to, count)
        to += count
    }

    private fun appendZeros(count: Int) {
        makeRoom(count)
        codes.fill(0, to, to + count)
        to += count
    }

    private fun makeRoom(count: Int) {
        if (to + count <= codes.size) return
        // What has been written out is dropped; the array grows only if that is not enough.
        val kept = to - from
        val target = if (kept + count <= codes.size) codes else ByteArray(maxOf(codes.size * 2, kept + count))
        System.arraycopy(codes, from, target, 0, kept)
        codes = target
        from = 0
        to = kept
    }

    companion object {
        /** The most bytes a frame's codes can begin before the frame. */
        const val MAX_RESERVOIR = 511
    }
}
