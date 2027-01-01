package com.acegears.drifter.core.common

import java.io.ByteArrayOutputStream

/**
 * One box of an MP4 file (an .m4a is one): its four letters, where it begins, how long it is
 * with its heading, and how long that heading is.
 */
data class Mp4Box(val kind: String, val at: Long, val size: Long, val heading: Int)

/** Where a file's index is among its outermost boxes, and whether sound lies behind it (so that a longer index moves it). */
data class Mp4Plan(val index: Mp4Box, val soundFollows: Boolean)

/**
 * A title, artist and album in an MP4 file, kept the way iTunes keeps them, which is what
 * players read: a box of the user's data in the file's index (`moov`), holding a list with
 * one entry a detail. The phone's own writer of MP4 files has no place for them, so they are
 * put into the index of a file it has finished: [index] makes the new index from the old.
 *
 * An index names places in the file (where each stretch of sound lies). When it stands
 * behind the sound, as the phone's writer leaves it, a longer index moves nothing; when it
 * stands ahead of the sound, every place it names lies further back by what it grew, and is
 * moved.
 */
object Mp4Details {
    /**
     * The heading of the box that begins at [sixteen]'s first byte, of which [left] bytes
     * remain to the end of what holds it; [at] is only carried into the answer. Null when
     * the bytes do not say a box that can be: shorter than its heading or longer than what
     * is left.
     */
    fun heading(sixteen: ByteArray, left: Long, at: Long = 0): Mp4Box? {
        if (sixteen.size < 8 || left < 8) return null
        val kind = String(sixteen, 4, 4, Charsets.ISO_8859_1)
        val stated = number(sixteen, 0, 4)
        return when (stated) {
            // Nothing: the box runs to the end.
            0L -> Mp4Box(kind, at, left, 8)
            // One: the real length follows in eight bytes.
            1L -> {
                if (sixteen.size < 16 || left < 16) return null
                val size = number(sixteen, 8, 8)
                if (size < 16 || size > left) null else Mp4Box(kind, at, size, 16)
            }
            else -> if (stated < 8 || stated > left) null else Mp4Box(kind, at, stated, 8)
        }
    }

    /** The boxes that fill [bytes] from [from] up to [to], in order; null when they do not fill it exactly. */
    fun boxes(bytes: ByteArray, from: Int, to: Int): List<Mp4Box>? {
        if (from < 0 || to > bytes.size || from > to) return null
        val found = ArrayList<Mp4Box>()
        var at = from
        while (at < to) {
            val head = bytes.copyOfRange(at, minOf(at + 16, to))
            val box = heading(head, (to - at).toLong(), at.toLong()) ?: return null
            found += box
            at += box.size.toInt()
        }
        return found
    }

    /**
     * What a file's outermost boxes ([top], in order) say of where details can go. Null when
     * the file has not exactly one index, or its index comes in pieces (`moof`): such a file
     * is left alone.
     */
    fun plan(top: List<Mp4Box>): Mp4Plan? {
        val index = top.singleOrNull { it.kind == "moov" } ?: return null
        if (top.any { it.kind == "moof" }) return null
        return Mp4Plan(index, soundFollows = top.any { it.kind == "mdat" && it.at > index.at })
    }

    /** The box that carries [tags] in a file's index; no bytes when there is nothing to say. */
    fun details(tags: SoundTags): ByteArray {
        val tidy = SoundTagWriter.tidy(tags)
        val list = ByteArrayOutputStream()
        for ((kind, text) in listOf("\u00A9nam" to tidy.title, "\u00A9ART" to tidy.artist, "\u00A9alb" to tidy.album)) {
            if (text.isEmpty()) continue
            // The kind of value (one: text in UTF-8), a language (none), then the words.
            list.write(box(kind, box("data", big(1, 4) + big(0, 4) + text.toByteArray(Charsets.UTF_8))))
        }
        if (list.size() == 0) return ByteArray(0)
        // Who looks after the list: a version of nothing, then "mdir" "appl" as iTunes writes it, and an empty name.
        val handler = box("hdlr", ByteArray(8) + "mdirappl".toByteArray(Charsets.ISO_8859_1) + ByteArray(9))
        return box("udta", box("meta", ByteArray(4) + handler + box("ilst", list.toByteArray())))
    }

    /**
     * A file's index ([moov], the whole box) with [tags] in it: what it held is kept in its
     * order, details that were there are replaced, and the new ones stand last. With
     * [soundFollows] (the index lies ahead of the sound) every place the index names is
     * moved by what the index grew. With nothing to say the index is given back as it is.
     * Null when [moov] is not an index that can be read, or a place would no longer fit.
     */
    fun index(moov: ByteArray, tags: SoundTags, soundFollows: Boolean): ByteArray? {
        val added = details(tags)
        if (added.isEmpty()) return moov
        val whole = heading(moov, moov.size.toLong()) ?: return null
        if (whole.kind != "moov" || whole.size != moov.size.toLong() || whole.heading != 8) return null
        val parts = boxes(moov, 8, moov.size) ?: return null
        val kept = ByteArrayOutputStream()
        for (part in parts) if (part.kind != "udta") kept.write(moov, part.at.toInt(), part.size.toInt())
        val made = box("moov", kept.toByteArray() + added)
        if (soundFollows && !move(made, 8, made.size - added.size, (made.size - moov.size).toLong())) return null
        return made
    }

    /**
     * A file's index ([moov], the whole box) that says where its one sound begins and how long
     * it is: an encoder puts silence of its own before a sound (and Drifter feeds it silence
     * after one, so that the sound's end comes out), and a list of edits in the track tells a
     * player to leave out [skipFrames] at the start and to stop after [soundFrames]. The
     * lengths the index states for the track and for the whole become the sound's; the sound
     * itself is not touched. Edits that were there are replaced. With [soundFollows] the places
     * the index names are moved by what it grew, as in [index].
     *
     * Null when [moov] is not the index of exactly one track that can be read, when the start
     * is no whole number of the units the track counts in, or when a figure does not fit.
     */
    fun trimmed(moov: ByteArray, skipFrames: Int, soundFrames: Long, sampleRate: Int, soundFollows: Boolean): ByteArray? {
        if (skipFrames < 0 || soundFrames <= 0 || sampleRate <= 0) return null
        val whole = heading(moov, moov.size.toLong()) ?: return null
        if (whole.kind != "moov" || whole.size != moov.size.toLong() || whole.heading != 8) return null
        val parts = boxes(moov, 8, moov.size) ?: return null
        val film = parts.singleOrNull { it.kind == "mvhd" } ?: return null
        val track = parts.singleOrNull { it.kind == "trak" } ?: return null
        val inTrack = boxes(moov, track.at.toInt() + track.heading, (track.at + track.size).toInt()) ?: return null
        val trackHeading = inTrack.singleOrNull { it.kind == "tkhd" } ?: return null
        val sound = inTrack.singleOrNull { it.kind == "mdia" } ?: return null
        val inSound = boxes(moov, sound.at.toInt() + sound.heading, (sound.at + sound.size).toInt()) ?: return null
        val soundHeading = inSound.singleOrNull { it.kind == "mdhd" } ?: return null

        // The whole counts in its own units (thousandths of a second, as a rule), the sound in its own (frames).
        val filmUnits = stated(moov, film, 0) ?: return null
        val soundUnits = stated(moov, soundHeading, 0) ?: return null
        if (filmUnits <= 0 || soundUnits <= 0) return null
        if (skipFrames.toLong() * soundUnits % sampleRate != 0L) return null
        val start = skipFrames.toLong() * soundUnits / sampleRate
        val length = (soundFrames * filmUnits + sampleRate / 2) / sampleRate
        if (start > Int.MAX_VALUE || length !in 1..0xFFFF_FFFFL) return null

        // One stretch: so long, from there, at its own speed.
        val edits = box("edts", box("elst", big(0, 4) + big(1, 4) + big(length, 4) + big(start, 4) + big(1, 2) + big(0, 2)))
        val newTrack = ByteArrayOutputStream()
        for (part in inTrack) {
            when (part.kind) {
                "tkhd" -> {
                    // A track's heading has its number and four spare bytes before its length.
                    newTrack.write(withLength(moov, part, 8, length) ?: return null)
                    newTrack.write(edits)
                }
                "edts" -> Unit
                else -> newTrack.write(moov, part.at.toInt(), part.size.toInt())
            }
        }
        val made = ByteArrayOutputStream()
        for (part in parts) {
            when (part) {
                film -> made.write(withLength(moov, part, 4, length) ?: return null)
                track -> made.write(box("trak", newTrack.toByteArray()))
                else -> made.write(moov, part.at.toInt(), part.size.toInt())
            }
        }
        val index = box("moov", made.toByteArray())
        if (soundFollows && !move(index, 8, index.size, (index.size - moov.size).toLong())) return null
        return index
    }

    /** Where a heading's own figures begin, after its version and the two times it was made and changed; null for a version that is not known. */
    private fun figures(bytes: ByteArray, box: Mp4Box): Pair<Int, Boolean>? {
        val at = box.at.toInt() + box.heading
        if (box.size < box.heading + 4) return null
        return when (bytes[at].toInt()) {
            0 -> at + 12 to false
            1 -> at + 20 to true
            else -> null
        }
    }

    /** The four-byte figure [after] bytes into a heading's own figures. */
    private fun stated(bytes: ByteArray, box: Mp4Box, after: Int): Long? {
        val (from, _) = figures(bytes, box) ?: return null
        if (from + after + 4 > box.at + box.size) return null
        return number(bytes, from + after, 4)
    }

    /** A heading with the length it states, [after] bytes into its own figures, set to [length]. */
    private fun withLength(bytes: ByteArray, box: Mp4Box, after: Int, length: Long): ByteArray? {
        val (from, wide) = figures(bytes, box) ?: return null
        val width = if (wide) 8 else 4
        if (from + after + width > box.at + box.size) return null
        val copy = bytes.copyOfRange(box.at.toInt(), (box.at + box.size).toInt())
        big(length, width).copyInto(copy, from + after - box.at.toInt())
        return copy
    }

    /** The boxes on the way down to a track's table of places. */
    private val way = setOf("trak", "mdia", "minf", "stbl")

    /** Moves every place named between [from] and [to] of [bytes] by [by]; false when something there cannot be read or moved. */
    private fun move(bytes: ByteArray, from: Int, to: Int, by: Long): Boolean {
        val parts = boxes(bytes, from, to) ?: return false
        for (part in parts) {
            val start = part.at.toInt() + part.heading
            val end = (part.at + part.size).toInt()
            when (part.kind) {
                in way -> if (!move(bytes, start, end, by)) return false
                "stco", "co64" -> {
                    val width = if (part.kind == "stco") 4 else 8
                    // A version and flags, how many places, then the places.
                    if (end - start < 8) return false
                    val count = number(bytes, start + 4, 4)
                    if (count * width > end - start - 8) return false
                    for (i in 0 until count.toInt()) {
                        val at = start + 8 + i * width
                        val moved = number(bytes, at, width) + by
                        if (moved < 0 || (width == 4 && moved > 0xFFFF_FFFFL)) return false
                        big(moved, width).copyInto(bytes, at)
                    }
                }
            }
        }
        return true
    }

    private fun box(kind: String, payload: ByteArray): ByteArray =
        big(payload.size + 8L, 4) + kind.toByteArray(Charsets.ISO_8859_1) + payload

    private fun big(value: Long, bytes: Int) = ByteArray(bytes) { (value shr (8 * (bytes - 1 - it))).toByte() }

    private fun number(bytes: ByteArray, at: Int, width: Int): Long =
        (0 until width).fold(0L) { sum, i -> (sum shl 8) or (bytes[at + i].toLong() and 0xFF) }
}
