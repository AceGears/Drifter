package com.acegears.drifter.core.common

import com.acegears.drifter.media.dsp.EffectSettings
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A stretch of the edited sound. Either part of the source, [sourceStart] until [sourceEnd]
 * in frames, played forwards or backwards; or silence of that length. Its loudness goes in a
 * straight line from [ampStart] at its first frame to [ampEnd] at its end (1 is unchanged).
 */
data class AudioSegment(
    val sourceStart: Long,
    val sourceEnd: Long,
    val silence: Boolean = false,
    val ampStart: Float = 1f,
    val ampEnd: Float = 1f,
    val reversed: Boolean = false,
) {
    val frames: Long get() = sourceEnd - sourceStart
}

/**
 * An edited sound: the order in which pieces of one source are played. The source's samples
 * are never changed; every edit only rearranges or re-weights these references. Positions are
 * in frames (one sample per channel) of the edited sound unless a name says "source".
 */
data class AudioEdit(
    val sampleRate: Int,
    val channels: Int,
    val sourceFrames: Long,
    val segments: List<AudioSegment>,
    /** The tempo and pitch the finished sound is played and exported at; cutting goes on in the sound's own frames. */
    val speed: SoundSpeed = SoundSpeed.PLAIN,
    /** Whether a join between pieces that do not continue each other is crossed over a few thousandths of a second. */
    val smoothCuts: Boolean = false,
    /** The equalizer the whole finished sound goes through; not enabled means none. */
    val tone: EffectSettings = EffectSettings(),
    /** The files the source is made of, in order, once there is more than the project's one clip; see [AudioSources]. */
    val parts: List<AudioPart> = emptyList(),
    /** A second sound mixed under the whole; null means none. */
    val under: UnderTrack? = null,
    /** Named places in the edited sound, in its order; see [Markers]. */
    val markers: List<AudioMarker> = emptyList(),
) {
    val frames: Long get() = segments.sumOf { it.frames }
    val durationMs: Long get() = if (sampleRate <= 0) 0 else frames * 1000 / sampleRate

    /** The length of what is heard and exported, which the tempo decides. */
    val outputFrames: Long get() = speed.outputFrames(frames)
    val outputDurationMs: Long get() = if (sampleRate <= 0) 0 else outputFrames * 1000 / sampleRate

    fun frameAt(ms: Long): Long = (ms * sampleRate / 1000).coerceIn(0, frames)
}

/**
 * The editing operations. Each takes a range [from, to) in frames of the edited sound and
 * returns a new edit; a range that is empty after clamping returns the edit it was given.
 */
object AudioEditor {
    const val MAX_AMPLITUDE = 16f

    fun initial(sampleRate: Int, channels: Int, sourceFrames: Long): AudioEdit =
        AudioEdit(sampleRate, channels, sourceFrames, if (sourceFrames > 0) listOf(AudioSegment(0, sourceFrames)) else emptyList())

    /** Sets the tempo and pitch of the whole finished sound, each held in its range. */
    fun setSpeed(edit: AudioEdit, speed: SoundSpeed): AudioEdit {
        val clean = SoundSpeed.sanitize(speed)
        return if (clean == edit.speed) edit else edit.copy(speed = clean)
    }

    /**
     * Adds another sound file after everything: the source grows by its length at the edit's
     * rate, and a piece playing all of it goes at the end. [parts] are the files the edit is
     * made of now ([AudioSources.of]). An empty file, one file too many, or parts that are
     * not this edit's give the edit back unchanged.
     */
    fun appendSource(edit: AudioEdit, parts: List<AudioPart>, added: AudioPart): AudioEdit {
        if (added.frames <= 0 || added.sampleRate <= 0 || added.channels <= 0) return edit
        if (parts.isEmpty() || parts.size >= AudioSources.MAX_PARTS || AudioSources.frames(parts, edit.sampleRate) != edit.sourceFrames) return edit
        val length = added.framesAt(edit.sampleRate)
        if (length <= 0) return edit
        return edit.copy(
            sourceFrames = edit.sourceFrames + length,
            segments = tidy(edit.segments + AudioSegment(edit.sourceFrames, edit.sourceFrames + length)),
            parts = parts + added,
        )
    }

    /** Puts a second sound under the edit, changes it, or (null) takes it away. An empty sound changes nothing. */
    fun setUnder(edit: AudioEdit, track: UnderTrack?): AudioEdit {
        val clean = if (track == null) null else UnderTracks.sanitize(track) ?: return edit
        return if (clean == edit.under) edit else edit.copy(under = clean)
    }

    fun setSmoothCuts(edit: AudioEdit, smooth: Boolean): AudioEdit = if (smooth == edit.smoothCuts) edit else edit.copy(smoothCuts = smooth)

    /**
     * Sets the equalizer of the whole finished sound: bands, bass, treble and level, each held
     * in its range. The player's other settings (balance, mono, width) are not part of an
     * edit's tone, and the limiter is always on, so a raised band bends at full scale instead
     * of wrapping round. A tone that changes nothing is no tone.
     */
    fun setTone(edit: AudioEdit, tone: EffectSettings): AudioEdit {
        val clean = tone.normalized().copy(balance = 0f, mono = false, stereoWidth = 1f, limiter = true)
        val changes = clean.bandGainsDb.any { it != 0f } || clean.preampDb != 0f || clean.bassDb != 0f || clean.trebleDb != 0f
        val set = if (changes) clean.copy(enabled = true) else EffectSettings()
        return if (set == edit.tone) edit else edit.copy(tone = set)
    }

    /** Removes the range; what follows moves up. */
    fun delete(edit: AudioEdit, from: Long, to: Long): AudioEdit {
        val (a, b) = range(edit, from, to) ?: return edit
        return moved(edit, change(edit, a, b) { emptyList() }) { Markers.afterDelete(it, a, b) }
    }

    /** Removes everything except the range. */
    fun keep(edit: AudioEdit, from: Long, to: Long): AudioEdit {
        val (a, b) = range(edit, from, to) ?: return edit
        if (a == 0L && b == edit.frames) return edit
        // What follows the range goes first, then what precedes it: a marker at the very end stays at the end.
        return moved(edit, edit.copy(segments = tidy(copy(edit, a, b)))) { Markers.afterDelete(Markers.afterDelete(it, b, edit.frames), 0, a) }
    }

    /** Replaces the range with silence of the same length. */
    fun silence(edit: AudioEdit, from: Long, to: Long): AudioEdit =
        change(edit, from, to) { inner -> listOf(silent(inner.sumOf { it.frames })) }

    fun insertSilence(edit: AudioEdit, at: Long, frames: Long): AudioEdit =
        if (frames <= 0) edit else paste(edit, listOf(silent(frames)), at)

    /** Repeats the range immediately after itself. Its markers stay in the first of the two. */
    fun duplicate(edit: AudioEdit, from: Long, to: Long): AudioEdit {
        val (a, b) = range(edit, from, to) ?: return edit
        return moved(edit, change(edit, a, b) { it + it }) { Markers.afterInsert(it, b, b - a) }
    }

    /** The pieces that make up the range, for pasting somewhere else. */
    fun copy(edit: AudioEdit, from: Long, to: Long): List<AudioSegment> {
        val (a, b) = range(edit, from, to) ?: return emptyList()
        val (_, rest) = cut(edit.segments, a)
        return cut(rest, b - a).first
    }

    fun paste(edit: AudioEdit, clip: List<AudioSegment>, at: Long): AudioEdit {
        if (clip.isEmpty()) return edit
        val place = at.coerceIn(0, edit.frames)
        val (before, after) = cut(edit.segments, place)
        return moved(edit, edit.copy(segments = tidy(before + clip + after))) { Markers.afterInsert(it, place, clip.sumOf { piece -> piece.frames }) }
    }

    /** Plays the range backwards. */
    fun reverse(edit: AudioEdit, from: Long, to: Long): AudioEdit {
        val (a, b) = range(edit, from, to) ?: return edit
        val turned = change(edit, a, b) { inner ->
            inner.asReversed().map { if (it.silence) it else it.copy(reversed = !it.reversed, ampStart = it.ampEnd, ampEnd = it.ampStart) }
        }
        return moved(edit, turned) { Markers.afterReverse(it, a, b) }
    }

    /** Puts a marker at [frame], under [label] if one is given. The edit as it was when there is one there already or the sound has its fill. */
    fun addMarker(edit: AudioEdit, frame: Long, label: String): AudioEdit {
        val place = frame.coerceIn(0, edit.frames)
        if (Markers.refusal(edit, place) != null) return edit
        return edit.copy(markers = Markers.tidy(edit.markers + AudioMarker(place, Markers.tidyLabel(label)), edit.frames))
    }

    /** Gives the marker at [frame] another name; an empty one leaves it called by its place. */
    fun renameMarker(edit: AudioEdit, frame: Long, label: String): AudioEdit {
        val name = Markers.tidyLabel(label)
        if (edit.markers.none { it.frame == frame && it.label != name }) return edit
        return edit.copy(markers = edit.markers.map { if (it.frame == frame) it.copy(label = name) else it })
    }

    fun removeMarker(edit: AudioEdit, frame: Long): AudioEdit =
        if (edit.markers.none { it.frame == frame }) edit else edit.copy(markers = edit.markers.filterNot { it.frame == frame })

    /** [after] with [before]'s markers moved as the change demands; an edit the change left alone is left alone. */
    private fun moved(before: AudioEdit, after: AudioEdit, move: (List<AudioMarker>) -> List<AudioMarker>): AudioEdit =
        if (after === before || before.markers.isEmpty()) after else after.copy(markers = Markers.tidy(move(before.markers), after.frames))

    /** Makes the range louder or quieter by [factor] (1 is no change). */
    fun amplify(edit: AudioEdit, from: Long, to: Long, factor: Float): AudioEdit {
        if (factor == 1f) return edit
        return change(edit, from, to) { inner -> inner.map { scale(it, factor, factor) } }
    }

    /** Rises from silence at the start of the range to the present loudness at its end. */
    fun fadeIn(edit: AudioEdit, from: Long, to: Long): AudioEdit = ramp(edit, from, to, rising = true)

    /** Falls from the present loudness at the start of the range to silence at its end. */
    fun fadeOut(edit: AudioEdit, from: Long, to: Long): AudioEdit = ramp(edit, from, to, rising = false)

    fun decibels(factor: Float): Float = if (factor <= 0f) Float.NEGATIVE_INFINITY else 20f * log10(factor)

    fun factor(decibels: Float): Float = 10f.pow(decibels / 20f)

    private fun ramp(edit: AudioEdit, from: Long, to: Long, rising: Boolean): AudioEdit {
        val (a, b) = range(edit, from, to) ?: return edit
        val length = (b - a).toFloat()
        var position = 0L
        return change(edit, a, b) { inner ->
            inner.map { segment ->
                val start = position / length
                position += segment.frames
                val end = position / length
                // Two straight ramps multiplied are not quite straight; a fade over an earlier
                // fade is drawn through its two end points.
                if (rising) scale(segment, start, end) else scale(segment, 1f - start, 1f - end)
            }
        }
    }

    private fun scale(segment: AudioSegment, atStart: Float, atEnd: Float): AudioSegment =
        if (segment.silence) {
            segment
        } else {
            segment.copy(
                ampStart = (segment.ampStart * atStart).coerceIn(0f, MAX_AMPLITUDE),
                ampEnd = (segment.ampEnd * atEnd).coerceIn(0f, MAX_AMPLITUDE),
            )
        }

    private fun silent(frames: Long) = AudioSegment(0, frames, silence = true)

    private fun range(edit: AudioEdit, from: Long, to: Long): Pair<Long, Long>? {
        val a = from.coerceIn(0, edit.frames)
        val b = to.coerceIn(0, edit.frames)
        return if (b > a) a to b else null
    }

    /** Replaces the pieces inside the range with whatever [replace] makes of them. */
    private fun change(edit: AudioEdit, from: Long, to: Long, replace: (List<AudioSegment>) -> List<AudioSegment>): AudioEdit {
        val (a, b) = range(edit, from, to) ?: return edit
        val (before, rest) = cut(edit.segments, a)
        val (inner, after) = cut(rest, b - a)
        val segments = tidy(before + replace(inner) + after)
        return if (segments == edit.segments) edit else edit.copy(segments = segments)
    }

    /** Divides a list of pieces at [at] frames from its start, splitting a piece if the point falls inside one. */
    private fun cut(segments: List<AudioSegment>, at: Long): Pair<List<AudioSegment>, List<AudioSegment>> {
        val before = ArrayList<AudioSegment>()
        val after = ArrayList<AudioSegment>()
        var position = 0L
        for (segment in segments) {
            val end = position + segment.frames
            when {
                end <= at -> before += segment
                position >= at -> after += segment
                else -> {
                    val (left, right) = split(segment, at - position)
                    before += left
                    after += right
                }
            }
            position = end
        }
        return before to after
    }

    private fun split(segment: AudioSegment, at: Long): Pair<AudioSegment, AudioSegment> {
        val middle = segment.ampStart + (segment.ampEnd - segment.ampStart) * (at.toFloat() / segment.frames)
        return when {
            segment.silence -> silent(at) to silent(segment.frames - at)
            // Played backwards, the first part heard is the end of the source range.
            segment.reversed -> segment.copy(sourceStart = segment.sourceEnd - at, ampEnd = middle) to
                segment.copy(sourceEnd = segment.sourceEnd - at, ampStart = middle)
            else -> segment.copy(sourceEnd = segment.sourceStart + at, ampEnd = middle) to
                segment.copy(sourceStart = segment.sourceStart + at, ampStart = middle)
        }
    }

    /** Drops empty pieces and joins neighbours that play as one, so edits do not pile up fragments. */
    private fun tidy(segments: List<AudioSegment>): List<AudioSegment> {
        val result = ArrayList<AudioSegment>(segments.size)
        for (segment in segments) {
            if (segment.frames <= 0) continue
            val last = result.lastOrNull()
            val joined = if (last == null) null else join(last, segment)
            if (joined != null) result[result.lastIndex] = joined else result += segment
        }
        return result
    }

    private fun join(first: AudioSegment, second: AudioSegment): AudioSegment? {
        if (first.silence && second.silence) return silent(first.frames + second.frames)
        if (first.silence || second.silence || first.reversed != second.reversed) return null
        val level = first.ampStart
        if (first.ampEnd != level || second.ampStart != level || second.ampEnd != level) return null
        return when {
            !first.reversed && first.sourceEnd == second.sourceStart -> first.copy(sourceEnd = second.sourceEnd)
            first.reversed && first.sourceStart == second.sourceEnd -> first.copy(sourceStart = second.sourceStart)
            else -> null
        }
    }
}

/** Where decoded sound comes from: 16-bit samples, channels interleaved, addressed by frame. */
interface PcmSource {
    val frames: Long
    val channels: Int

    /** Fills [into] with [count] frames starting at source frame [frame]. */
    fun read(frame: Long, count: Int, into: ShortArray)
}

/**
 * Plays an [AudioEdit] into sample buffers: for any stretch of the edited sound it fetches
 * the right source frames, turns them round where reversed, applies the loudness ramp and
 * limits the result to what 16 bits can hold. Used for preview, for exporting and for
 * measuring. Not safe for use from two threads at once.
 */
class AudioRenderer(private val edit: AudioEdit, private val source: PcmSource) : SoundStream {
    private val channels = edit.channels
    private var scratch = ShortArray(0)
    private val smoother = if (edit.smoothCuts) CutSmoother(edit, source) else null

    override val frames: Long get() = edit.frames

    /** Writes up to [count] frames starting at [from] into [out]; returns how many were written. */
    override fun render(from: Long, count: Int, out: ShortArray): Int {
        var written = 0
        var segmentStart = 0L
        for (segment in edit.segments) {
            val segmentEnd = segmentStart + segment.frames
            val wanted = from + written
            if (written >= count) break
            if (segmentEnd > wanted) {
                val offset = wanted - segmentStart
                val take = min((segmentEnd - wanted).toInt().toLong(), (count - written).toLong()).toInt()
                fill(segment, offset, take, out, written * channels)
                written += take
            }
            segmentStart = segmentEnd
        }
        smoother?.apply(from, written, out)
        return written
    }

    private fun fill(segment: AudioSegment, offset: Long, count: Int, out: ShortArray, outIndex: Int) {
        val samples = count * channels
        if (segment.silence) {
            out.fill(0, outIndex, outIndex + samples)
            return
        }
        if (scratch.size < samples) scratch = ShortArray(samples)
        val first = if (segment.reversed) segment.sourceEnd - offset - count else segment.sourceStart + offset
        source.read(first, count, scratch)
        val step = (segment.ampEnd - segment.ampStart) / segment.frames
        for (i in 0 until count) {
            val amp = segment.ampStart + step * (offset + i)
            val sourceIndex = (if (segment.reversed) count - 1 - i else i) * channels
            val target = outIndex + i * channels
            for (c in 0 until channels) {
                val value = scratch[sourceIndex + c]
                out[target + c] = if (amp == 1f) value else (value * amp).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }
    }
}

object AudioAnalysis {
    private const val BLOCK_FRAMES = 4096

    /** The loudest sample between [from] and [to], as a fraction of full scale (0 to 1). */
    fun peak(renderer: AudioRenderer, from: Long, to: Long, channels: Int = 1, isActive: () -> Boolean = { true }): Float {
        val buffer = ShortArray(BLOCK_FRAMES * max(1, channels))
        var position = from
        var peak = 0
        while (position < to && isActive()) {
            val got = renderer.render(position, min(BLOCK_FRAMES.toLong(), to - position).toInt(), buffer)
            if (got <= 0) break
            for (i in 0 until got * max(1, channels)) peak = max(peak, abs(buffer[i].toInt()))
            position += got
        }
        return peak / 32768f
    }
}

/** A compact picture of a sound: the lowest and highest sample in each run of [framesPerBucket] frames. */
class WaveformPeaks(val framesPerBucket: Int, val min: ShortArray, val max: ShortArray) {
    val buckets: Int get() = min.size
}

/** Builds [WaveformPeaks] as decoded sound arrives, a block at a time. */
class PeakBuilder(private val channels: Int, private val framesPerBucket: Int) {
    private var mins = ShortArray(1024)
    private var maxs = ShortArray(1024)
    private var count = 0
    private var inBucket = 0
    private var low = Short.MAX_VALUE
    private var high = Short.MIN_VALUE

    fun add(samples: ShortArray, frames: Int) {
        for (frame in 0 until frames) {
            for (c in 0 until channels) {
                val value = samples[frame * channels + c]
                if (value < low) low = value
                if (value > high) high = value
            }
            if (++inBucket == framesPerBucket) flush()
        }
    }

    fun build(): WaveformPeaks {
        if (inBucket > 0) flush()
        return WaveformPeaks(framesPerBucket, mins.copyOf(count), maxs.copyOf(count))
    }

    private fun flush() {
        if (count == mins.size) {
            mins = mins.copyOf(count * 2)
            maxs = maxs.copyOf(count * 2)
        }
        mins[count] = low
        maxs[count] = high
        count++
        inBucket = 0
        low = Short.MAX_VALUE
        high = Short.MIN_VALUE
    }
}

object EditedWaveform {
    /**
     * Fills [outMin] and [outMax] (-1 to 1) with the outline of the edited sound between
     * [fromFrame] and [toFrame], one entry per screen column, by looking each column up in
     * the source's [peaks] through the edit's pieces.
     */
    fun columns(edit: AudioEdit, peaks: WaveformPeaks, fromFrame: Long, toFrame: Long, columns: Int, outMin: FloatArray, outMax: FloatArray) {
        val span = (toFrame - fromFrame).toDouble()
        if (columns <= 0 || span <= 0) return
        var index = 0
        var segmentStart = 0L
        for (column in 0 until columns) {
            val start = fromFrame + (span * column / columns).toLong()
            val end = max(start + 1, fromFrame + (span * (column + 1) / columns).toLong())
            var low = 0f
            var high = 0f
            var any = false
            // Columns go left to right, so the search for the first piece never goes backwards.
            while (index < edit.segments.size && segmentStart + edit.segments[index].frames <= start) {
                segmentStart += edit.segments[index].frames
                index++
            }
            var i = index
            var pieceStart = segmentStart
            while (i < edit.segments.size && pieceStart < end) {
                val segment = edit.segments[i]
                val a = max(start, pieceStart) - pieceStart
                val b = min(end, pieceStart + segment.frames) - pieceStart
                if (b > a) {
                    if (segment.silence) {
                        if (!any) any = true
                    } else {
                        val sourceA = if (segment.reversed) segment.sourceEnd - b else segment.sourceStart + a
                        val sourceB = if (segment.reversed) segment.sourceEnd - a else segment.sourceStart + b
                        val amp = segment.ampStart + (segment.ampEnd - segment.ampStart) * ((a + b) / 2f / segment.frames)
                        val firstBucket = (sourceA / peaks.framesPerBucket).toInt().coerceIn(0, max(0, peaks.buckets - 1))
                        val lastBucket = ((sourceB - 1) / peaks.framesPerBucket).toInt().coerceIn(firstBucket, max(firstBucket, peaks.buckets - 1))
                        if (peaks.buckets > 0) {
                            for (bucket in firstBucket..lastBucket) {
                                val bucketLow = peaks.min[bucket] * amp / 32768f
                                val bucketHigh = peaks.max[bucket] * amp / 32768f
                                if (!any || bucketLow < low) low = bucketLow
                                if (!any || bucketHigh > high) high = bucketHigh
                                any = true
                            }
                        }
                    }
                }
                pieceStart += segment.frames
                i++
            }
            outMin[column] = low.coerceIn(-1f, 1f)
            outMax[column] = high.coerceIn(-1f, 1f)
        }
    }
}

data class WavInfo(val sampleRate: Int, val channels: Int, val dataBytes: Long)

/** The 44-byte header of a plain 16-bit WAV file, which is what Drifter records and can export. */
object Wav {
    const val HEADER_BYTES = 44
    private const val MAX_UINT = 0xFFFFFFFFL

    /** [afterBytes] is what follows the sound in the file (a list of its details), which the file's own length counts too. */
    fun header(sampleRate: Int, channels: Int, dataBytes: Long, afterBytes: Int = 0): ByteArray {
        // WAV counts its length in 32 bits; anything longer is written as the largest it can say.
        val data = min(dataBytes, MAX_UINT - 36 - afterBytes)
        val header = ByteArray(HEADER_BYTES)
        ascii(header, 0, "RIFF")
        int32(header, 4, data + 36 + afterBytes)
        ascii(header, 8, "WAVE")
        ascii(header, 12, "fmt ")
        int32(header, 16, 16)
        int16(header, 20, 1)
        int16(header, 22, channels)
        int32(header, 24, sampleRate.toLong())
        int32(header, 28, sampleRate.toLong() * channels * 2)
        int16(header, 32, channels * 2)
        int16(header, 34, 16)
        ascii(header, 36, "data")
        int32(header, 40, data)
        return header
    }

    /** Reads a header written by [header]; null for anything else. */
    fun parse(header: ByteArray): WavInfo? {
        if (header.size < HEADER_BYTES) return null
        if (text(header, 0) != "RIFF" || text(header, 8) != "WAVE" || text(header, 12) != "fmt " || text(header, 36) != "data") return null
        if (uint16(header, 20) != 1 || uint16(header, 34) != 16) return null
        val channels = uint16(header, 22)
        val rate = uint32(header, 24).toInt()
        if (channels !in 1..2 || rate <= 0) return null
        return WavInfo(rate, channels, uint32(header, 40))
    }

    private fun ascii(target: ByteArray, at: Int, text: String) {
        for (i in text.indices) target[at + i] = text[i].code.toByte()
    }

    private fun text(source: ByteArray, at: Int): String = String(source, at, 4, Charsets.US_ASCII)

    private fun int16(target: ByteArray, at: Int, value: Int) {
        target[at] = value.toByte()
        target[at + 1] = (value shr 8).toByte()
    }

    private fun int32(target: ByteArray, at: Int, value: Long) {
        for (i in 0 until 4) target[at + i] = (value shr (8 * i)).toByte()
    }

    private fun uint16(source: ByteArray, at: Int): Int = (source[at].toInt() and 0xFF) or ((source[at + 1].toInt() and 0xFF) shl 8)

    private fun uint32(source: ByteArray, at: Int): Long {
        var value = 0L
        for (i in 0 until 4) value = value or ((source[at + i].toLong() and 0xFF) shl (8 * i))
        return value
    }
}
