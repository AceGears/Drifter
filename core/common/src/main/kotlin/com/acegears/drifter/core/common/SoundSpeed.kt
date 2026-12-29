package com.acegears.drifter.core.common

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How fast a whole sound plays and how high it sounds, each without the other: [tempo] 2 is
 * twice as fast at the same pitch; [semitones] 12 is an octave higher at the same tempo.
 */
data class SoundSpeed(val tempo: Float = 1f, val semitones: Float = 0f) {
    val isPlain: Boolean get() = tempo == 1f && semitones == 0f

    /** The factor every pitch is multiplied by. */
    val pitchRatio: Double get() = 2.0.pow(semitones / 12.0)

    /** How many frames a sound of [sourceFrames] has at this tempo. */
    fun outputFrames(sourceFrames: Long): Long = if (tempo == 1f) sourceFrames else (sourceFrames / tempo.toDouble()).roundToLong()

    /** The frame of the sound itself that is heard at [outputFrame] of the result. */
    fun toSource(outputFrame: Long): Long = if (tempo == 1f) outputFrame else (outputFrame * tempo.toDouble()).roundToLong()

    /** The frame of the result at which [sourceFrame] of the sound itself is heard. */
    fun toOutput(sourceFrame: Long): Long = if (tempo == 1f) sourceFrame else (sourceFrame / tempo.toDouble()).roundToLong()

    companion object {
        val PLAIN = SoundSpeed()
        const val MIN_TEMPO = 0.5f
        const val MAX_TEMPO = 2f
        const val MAX_SEMITONES = 12f

        fun sanitize(speed: SoundSpeed): SoundSpeed {
            val tempo = if (speed.tempo.isNaN()) 1f else speed.tempo.coerceIn(MIN_TEMPO, MAX_TEMPO)
            val semitones = if (speed.semitones.isNaN()) 0f else speed.semitones.coerceIn(-MAX_SEMITONES, MAX_SEMITONES)
            return if (tempo == speed.tempo && semitones == speed.semitones) speed else SoundSpeed(tempo, semitones)
        }
    }
}

/**
 * Plays a sound at another tempo and pitch. Two steps, each skipped when it has nothing to
 * do: first the sound is made longer or shorter without changing its pitch, by laying
 * short overlapping pieces of it closer together or further apart, each moved a little so
 * that it lines up with the one before (so that they add up instead of cancelling); then it
 * is read faster or slower, which changes pitch and length together and brings the length
 * to what the tempo asks. Reading faster would fold what becomes too high back into what
 * can be heard, so that part is filtered out first.
 *
 * Any stretch of the result can be asked for. Asking for stretches one after another gives
 * exactly what asking for the whole gives; after a jump the pieces are lined up afresh, so
 * single samples may differ from a run that came from the start, though not the sound.
 * Not safe for use from two threads at once.
 */
class SpeedRenderer(private val source: PcmSource, speed: SoundSpeed, sampleRate: Int) {
    val channels: Int = source.channels
    private val speed = SoundSpeed.sanitize(speed)

    /** The length of the result. */
    val frames: Long = this.speed.outputFrames(source.frames)

    private val pitch = this.speed.pitchRatio
    private val resamples = abs(pitch - 1.0) > 1e-9

    // Frames of the sound used for each frame of the stretched sound.
    private val alpha = this.speed.tempo / pitch
    private val stream: Stream = if (abs(alpha - 1.0) < 1e-9) Direct() else Stretched(alpha, sampleRate)

    // The filter is narrowed when reading faster, so that nothing ends above what the rate can hold.
    private val cutoff = min(1.0, 1.0 / pitch)
    private val reach = ceil(FILTER_REACH / cutoff).toInt()
    private val weights = DoubleArray(reach * 2)
    private var scratch = ShortArray(0)

    /** Writes up to [count] frames of the result starting at [from] into [out]; returns how many were written. */
    fun render(from: Long, count: Int, out: ShortArray): Int {
        val wanted = min(count.toLong(), frames - from).toInt()
        if (from < 0 || wanted <= 0) return 0
        if (speed.isPlain) {
            source.read(from, wanted, out)
            return wanted
        }
        if (!resamples) {
            stream.prepare(from, from + wanted)
            for (i in 0 until wanted) {
                for (c in 0 until channels) out[i * channels + c] = toSample(stream.at(from + i, c).toDouble())
            }
            return wanted
        }
        stream.prepare(floor(from * pitch).toLong() - reach + 1, floor((from + wanted - 1) * pitch).toLong() + reach + 1)
        for (i in 0 until wanted) {
            val position = (from + i) * pitch
            val whole = floor(position).toLong()
            val part = position - whole
            var total = 0.0
            for (k in 0 until reach * 2) {
                val weight = weight(k - reach + 1 - part)
                weights[k] = weight
                total += weight
            }
            for (c in 0 until channels) {
                var sum = 0.0
                for (k in 0 until reach * 2) sum += weights[k] * stream.at(whole + k - reach + 1, c)
                out[i * channels + c] = toSample(sum / total)
            }
        }
        return wanted
    }

    /** A sinc narrowed to the cut-off and faded out towards its ends. */
    private fun weight(distance: Double): Double {
        if (abs(distance) >= reach) return 0.0
        val x = PI * cutoff * distance
        val sinc = if (abs(x) < 1e-9) 1.0 else sin(x) / x
        return sinc * (0.5 + 0.5 * cos(PI * distance / reach))
    }

    private fun toSample(value: Double): Short = value.roundToInt().coerceIn(-32768, 32767).toShort()

    /** Reads frames of the sound as numbers; outside the sound there is silence. */
    private fun readSource(frame: Long, count: Int, into: FloatArray) {
        val samples = count * channels
        if (scratch.size < samples) scratch = ShortArray(samples)
        val first = max(frame, 0L)
        val last = min(frame + count, source.frames)
        into.fill(0f, 0, samples)
        if (last <= first) return
        val available = (last - first).toInt()
        source.read(first, available, scratch)
        val offset = ((first - frame) * channels).toInt()
        for (i in 0 until available * channels) into[offset + i] = scratch[i].toFloat()
    }

    /** The sound after the first step, a stretch of which is held ready at a time. */
    private abstract inner class Stream {
        protected var held = FloatArray(0)
        protected var heldFrom = 0L
        protected var heldFrames = 0

        /** Makes frames [from] to [to] ready for [at]. */
        abstract fun prepare(from: Long, to: Long)

        fun at(frame: Long, channel: Int): Float {
            val index = frame - heldFrom
            return if (index < 0 || index >= heldFrames) 0f else held[(index * channels).toInt() + channel]
        }
    }

    /** No stretching: the sound itself. */
    private inner class Direct : Stream() {
        override fun prepare(from: Long, to: Long) {
            val count = (to - from).toInt()
            if (held.size < count * channels) held = FloatArray(count * channels)
            readSource(from, count, held)
            heldFrom = from
            heldFrames = count
        }
    }

    /** The sound made longer or shorter at the same pitch. */
    private inner class Stretched(private val alpha: Double, sampleRate: Int) : Stream() {
        private val hop = max(64, (sampleRate * PIECE_SECONDS / 2).roundToInt())
        private val piece = hop * 2
        private val search = max(16, (sampleRate * SEARCH_SECONDS).roundToInt())
        private val fade = FloatArray(piece) { (0.5 - 0.5 * cos(2 * PI * it / piece)).toFloat() }
        private val adding = FloatArray(piece * channels)
        private val taken = FloatArray(piece * channels)
        private val before = FloatArray(hop * channels)
        private val around = FloatArray((search * 2 + hop) * channels)
        private var next = -1L
        private var lastTaken = 0L
        private var fresh = true

        override fun prepare(from: Long, to: Long) {
            val first = max(from, 0L)
            val made = heldFrom + heldFrames
            if (next < 0 || first < heldFrom || first > made + piece) {
                // A jump: start again a little before what is asked for.
                next = first / hop
                heldFrom = next * hop
                heldFrames = 0
                adding.fill(0f)
                fresh = true
            } else if (first - heldFrom > KEPT_BEHIND) {
                val drop = (first - heldFrom - KEPT_BEHIND).toInt()
                held.copyInto(held, 0, drop * channels, heldFrames * channels)
                heldFrom += drop
                heldFrames -= drop
            }
            while (heldFrom + heldFrames < to) step()
        }

        private fun step() {
            val nominal = (next * hop * alpha).roundToLong()
            val from = if (fresh) nominal else lineUp(nominal, lastTaken + hop)
            readSource(from, piece, taken)
            for (i in 0 until piece) {
                // The first piece after a start or a jump begins at full level: there is none before it to fade from.
                val weight = if (fresh && i < hop) 1f else fade[i]
                for (c in 0 until channels) adding[i * channels + c] += taken[i * channels + c] * weight
            }
            val needed = (heldFrames + hop) * channels
            if (held.size < needed) held = held.copyOf(max(needed, held.size * 2))
            adding.copyInto(held, heldFrames * channels, 0, hop * channels)
            heldFrames += hop
            adding.copyInto(adding, 0, hop * channels, piece * channels)
            adding.fill(0f, hop * channels, piece * channels)
            lastTaken = from
            fresh = false
            next++
        }

        /**
         * Where to take the next piece from: near [nominal], at the place whose start is most
         * like the sound that naturally follows the piece before, which starts at [follows].
         */
        private fun lineUp(nominal: Long, follows: Long): Long {
            if (abs(follows - nominal) <= search) return follows
            readSource(follows, hop, before)
            readSource(nominal - search, search * 2 + hop, around)
            var best = score(search)
            var bestShift = 0
            for (shift in -search..search) {
                if (shift == 0) continue
                val found = score(shift + search)
                if (found > best + 1e-6) {
                    best = found
                    bestShift = shift
                }
            }
            return nominal + bestShift
        }

        /** How alike the sound that follows and the sound [offset] frames into the search are, loudness aside. */
        private fun score(offset: Int): Double {
            var product = 0.0
            var energy = 0.0
            var i = 0
            while (i < hop) {
                var a = 0f
                var b = 0f
                for (c in 0 until channels) {
                    a += before[i * channels + c]
                    b += around[(offset + i) * channels + c]
                }
                product += a * b
                energy += b * b
                i += 2
            }
            return product / sqrt(energy + 1e-9)
        }
    }

    private companion object {
        const val FILTER_REACH = 8
        const val PIECE_SECONDS = 0.03
        const val SEARCH_SECONDS = 0.008
        const val KEPT_BEHIND = 256
    }
}
