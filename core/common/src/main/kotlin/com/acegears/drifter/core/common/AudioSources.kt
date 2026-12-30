package com.acegears.drifter.core.common

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One of the sound files an edit is made of, as it was when it was added: where it is, what
 * it is called, and the rate, channels and length it decoded to. An edit only fits files
 * that still decode to exactly this.
 */
data class AudioPart(val uri: String, val name: String, val sampleRate: Int, val channels: Int, val frames: Long) {
    /** How long it is in an edit at [rate], to the nearest frame. */
    fun framesAt(rate: Int): Long = if (rate == sampleRate || sampleRate <= 0) frames else (frames * rate + sampleRate / 2) / sampleRate
}

/**
 * An edit's source is its sound files one after another, each brought to the edit's own rate
 * and channels; its pieces count frames in that one long sound. The first file decides the
 * rate and the channels.
 */
object AudioSources {
    /** Each file is held open while editing; more than this is a mixing desk's work. */
    const val MAX_PARTS = 16

    /** The files a sound project is made of. A project from before files could be joined has one: its clip. */
    fun of(project: Project): List<AudioPart> {
        val edit = project.audioEdit ?: return emptyList()
        if (edit.parts.isNotEmpty()) return edit.parts
        val clip = project.clips.firstOrNull() ?: return emptyList()
        return listOf(AudioPart(clip.sourceUri, clip.sourceName, edit.sampleRate, edit.channels, edit.sourceFrames))
    }

    /** "44.1 kHz stereo". */
    fun format(sampleRate: Int, channels: Int): String {
        val thousands = sampleRate / 1000.0
        val number = if (sampleRate % 1000 == 0) (sampleRate / 1000).toString() else thousands.toString().trimEnd('0').trimEnd('.')
        return "$number kHz " + if (channels == 1) "mono" else "stereo"
    }

    /** [part]'s name, with what was done to make it fit an edit at [sampleRate] with [channels] when anything was. */
    fun named(part: AudioPart, sampleRate: Int, channels: Int): String {
        val name = part.name.ifEmpty { "a sound" }
        return if (part.sampleRate == sampleRate && part.channels == channels) name else "$name (converted from ${format(part.sampleRate, part.channels)})"
    }

    /** "Made of 2 sounds: one.wav, two.wav (converted from 22.05 kHz mono)."; null for a single sound. */
    fun inWords(parts: List<AudioPart>, sampleRate: Int, channels: Int): String? =
        if (parts.size < 2) null else "Made of ${parts.size} sounds: ${parts.joinToString(", ") { named(it, sampleRate, channels) }}."

    /** How long [parts] are together at [rate]. */
    fun frames(parts: List<AudioPart>, rate: Int): Long = parts.sumOf { it.framesAt(rate) }
}

/** A decoded sound and the rate it is at. */
class SourcePart(val source: PcmSource, val sampleRate: Int)

/**
 * Several decoded sounds read as one: one after another, each at [sampleRate] and with
 * [channels] channels whatever it has itself. One channel fills both; two are mixed into
 * one; another rate is converted with a filter that leaves out what the new rate cannot
 * hold. Outside the sound there is silence. Not for two threads at once.
 */
class JoinedSource(parts: List<SourcePart>, private val sampleRate: Int, override val channels: Int) : PcmSource {
    private val converted = parts.map { Converted(it.source, it.sampleRate, sampleRate, channels) }
    private val starts = LongArray(converted.size + 1).also { starts ->
        converted.forEachIndexed { index, part -> starts[index + 1] = starts[index] + part.frames }
    }

    override val frames: Long get() = starts[converted.size]

    override fun read(frame: Long, count: Int, into: ShortArray) {
        into.fill(0, 0, count * channels)
        val to = frame + count
        for (index in converted.indices) {
            val first = max(frame, starts[index])
            val last = min(to, starts[index + 1])
            if (last <= first) continue
            converted[index].read(first - starts[index], (last - first).toInt(), into, ((first - frame) * channels).toInt())
        }
    }
}

/** One sound at another rate and channel count. */
private class Converted(private val source: PcmSource, private val fromRate: Int, private val toRate: Int, private val channels: Int) {
    val frames: Long = if (fromRate == toRate) source.frames else (source.frames * toRate + fromRate / 2) / fromRate

    // Narrowed when the rate goes down, so that nothing ends above what the new rate can hold.
    private val cutoff = min(1.0, toRate.toDouble() / fromRate)
    private val reach = ceil(FILTER_REACH / cutoff).toInt()
    private val weights = DoubleArray(reach * 2)
    private var own = ShortArray(0)
    private var mixed = FloatArray(0)

    /** Writes [count] frames from [frame] of the converted sound into [into] at [offset] samples. */
    fun read(frame: Long, count: Int, into: ShortArray, offset: Int) {
        if (fromRate == toRate) {
            load(frame, count)
            for (i in 0 until count * channels) into[offset + i] = mixed[i].roundToInt().toShort()
            return
        }
        // The source frames the filter reaches for the first and the last frame asked for.
        val firstWhole = frame * fromRate / toRate
        val lastWhole = (frame + count - 1) * fromRate / toRate
        val loadedFrom = firstWhole - reach + 1
        load(loadedFrom, (lastWhole + reach - loadedFrom + 1).toInt())
        for (i in 0 until count) {
            val scaled = (frame + i) * fromRate
            val whole = scaled / toRate
            val part = (scaled % toRate).toDouble() / toRate
            var total = 0.0
            for (k in 0 until reach * 2) {
                val weight = weight(k - reach + 1 - part)
                weights[k] = weight
                total += weight
            }
            val base = ((whole - reach + 1 - loadedFrom) * channels).toInt()
            for (c in 0 until channels) {
                var sum = 0.0
                for (k in 0 until reach * 2) sum += weights[k] * mixed[base + k * channels + c]
                into[offset + i * channels + c] = (sum / total).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }
    }

    /** Fills [mixed] with [count] frames of the source from [frame], in the channels wanted; silence outside it. */
    private fun load(frame: Long, count: Int) {
        val samples = count * channels
        if (mixed.size < samples) mixed = FloatArray(samples)
        mixed.fill(0f, 0, samples)
        val first = max(frame, 0L)
        val last = min(frame + count, source.frames)
        if (last <= first) return
        val got = (last - first).toInt()
        val has = source.channels
        if (own.size < got * has) own = ShortArray(got * has)
        source.read(first, got, own)
        val at = ((first - frame) * channels).toInt()
        for (i in 0 until got) {
            when {
                has == channels -> for (c in 0 until channels) mixed[at + i * channels + c] = own[i * has + c].toFloat()
                has == 1 -> for (c in 0 until channels) mixed[at + i * channels + c] = own[i].toFloat()
                else -> {
                    // More channels than wanted: their mean in each.
                    var sum = 0f
                    for (c in 0 until has) sum += own[i * has + c]
                    for (c in 0 until channels) mixed[at + i * channels + c] = sum / has
                }
            }
        }
    }

    /** A sinc narrowed to the cut-off and faded out towards its ends. */
    private fun weight(distance: Double): Double {
        if (abs(distance) >= reach) return 0.0
        val x = PI * cutoff * distance
        val sinc = if (abs(x) < 1e-9) 1.0 else sin(x) / x
        return sinc * (0.5 + 0.5 * cos(PI * distance / reach))
    }

    private companion object {
        const val FILTER_REACH = 8.0
    }
}

/** A sound's outline, how many frames it has and the rate it is at. */
class PeaksPart(val peaks: WaveformPeaks, val frames: Long, val sampleRate: Int)

object JoinedPeaks {
    /**
     * The outline of several sounds one after another at [rate], from each one's own outline.
     * A sound at another rate is squeezed or stretched to the length it has at [rate]; a
     * bucket that lies over two sounds holds both. One sound at [rate] is its own outline.
     */
    fun of(parts: List<PeaksPart>, rate: Int): WaveformPeaks {
        val only = parts.singleOrNull()
        if (only != null && only.sampleRate == rate) return only.peaks
        val perBucket = parts.firstOrNull()?.peaks?.framesPerBucket ?: 256
        val lengths = parts.map { if (it.sampleRate == rate || it.sampleRate <= 0) it.frames else (it.frames * rate + it.sampleRate / 2) / it.sampleRate }
        val total = lengths.sum()
        val buckets = ((total + perBucket - 1) / perBucket).toInt()
        val lows = ShortArray(buckets)
        val highs = ShortArray(buckets)
        var start = 0L
        parts.forEachIndexed { index, part ->
            val length = lengths[index]
            if (length > 0 && part.peaks.buckets > 0) {
                val firstBucket = (start / perBucket).toInt()
                val lastBucket = ((start + length - 1) / perBucket).toInt()
                for (bucket in firstBucket..lastBucket) {
                    // The stretch of this sound, in its own frames, that the bucket lies over.
                    val from = max(bucket.toLong() * perBucket, start) - start
                    val to = min((bucket + 1L) * perBucket, start + length) - start
                    val ownFrom = from * part.frames / length
                    val ownTo = max(ownFrom + 1, to * part.frames / length)
                    val a = (ownFrom / part.peaks.framesPerBucket).toInt().coerceIn(0, part.peaks.buckets - 1)
                    val b = ((ownTo - 1) / part.peaks.framesPerBucket).toInt().coerceIn(a, part.peaks.buckets - 1)
                    var low = part.peaks.min[a]
                    var high = part.peaks.max[a]
                    for (own in a + 1..b) {
                        if (part.peaks.min[own] < low) low = part.peaks.min[own]
                        if (part.peaks.max[own] > high) high = part.peaks.max[own]
                    }
                    // The first sound to reach a bucket sets it; a later one only widens it.
                    val fresh = bucket.toLong() * perBucket >= start
                    lows[bucket] = if (fresh || low < lows[bucket]) low else lows[bucket]
                    highs[bucket] = if (fresh || high > highs[bucket]) high else highs[bucket]
                }
            }
            start += length
        }
        return WaveformPeaks(perBucket, lows, highs)
    }
}
