package com.acegears.drifter.media.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A radix-2 fast Fourier transform of a fixed size (a power of two). Nothing is allocated after construction. */
class Fft(val size: Int) {
    private val cosTable = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sinTable = FloatArray(size / 2) { sin(2 * PI * it / size).toFloat() }
    private val reversed = IntArray(size)

    init {
        require(size >= 2 && size and (size - 1) == 0) { "size must be a power of two" }
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) reversed[i] = Integer.reverse(i) ushr (32 - bits)
    }

    /** Replaces the signal in [re] and [im] with its spectrum. */
    fun transform(re: FloatArray, im: FloatArray) {
        for (i in 0 until size) {
            val j = reversed[i]
            if (j > i) {
                val r = re[i]
                re[i] = re[j]
                re[j] = r
                val m = im[i]
                im[i] = im[j]
                im[j] = m
            }
        }
        var half = 1
        while (half < size) {
            val stride = size / (half * 2)
            var start = 0
            while (start < size) {
                var k = 0
                for (i in start until start + half) {
                    val wr = cosTable[k]
                    val wi = -sinTable[k]
                    val j = i + half
                    val tr = wr * re[j] - wi * im[j]
                    val ti = wr * im[j] + wi * re[j]
                    re[j] = re[i] - tr
                    im[j] = im[i] - ti
                    re[i] += tr
                    im[i] += ti
                    k += stride
                }
                start += half * 2
            }
            half *= 2
        }
    }
}

/**
 * What one short stretch of sound looked like: its spectrum in [AudioAnalyzer.BANDS] bands
 * from low to high (each 0–1 on a decibel scale), its waveform, and a few summary figures.
 * [timeNanos] is when that stretch is heard.
 */
class AnalysisFrame {
    val bands = FloatArray(AudioAnalyzer.BANDS)
    val wave = FloatArray(AudioAnalyzer.WAVE_POINTS)

    /** Loudness (root mean square), 0–1. */
    var level = 0f

    /** The largest sample, 0–1. */
    var peak = 0f
    var bass = 0f
    var mid = 0f
    var treble = 0f

    /** How suddenly the sound changed from the frame before, 0–1: a drum hit is high, a held note zero. */
    var onset = 0f
    var timeNanos = 0L

    /** Which frame this is, counted from 1; 0 while it is being written. */
    @Volatile
    var sequence = 0L

    fun copyFrom(other: AnalysisFrame) {
        other.bands.copyInto(bands)
        other.wave.copyInto(wave)
        level = other.level
        peak = other.peak
        bass = other.bass
        mid = other.mid
        treble = other.treble
        onset = other.onset
        timeNanos = other.timeNanos
    }
}

/**
 * Listens to the sound being played and describes it for the visualizers. One thread (the
 * audio thread) feeds it samples; another (the screen) reads the description of the moment
 * now being heard. Neither waits for the other and nothing is allocated while it runs.
 *
 * Sound reaches a player some time before it is heard, in bursts. So each frame is stamped
 * not with the time it arrived but with the time it will be heard, counted from the samples
 * themselves: the first sample after a start or a seek is heard at once, and each later one
 * follows its predecessor by one sample period. After a pause, new sound is heard behind
 * whatever was still queued when the pause began.
 *
 * A player also calls [reset] where nothing was thrown away: between two tracks played
 * without a gap, and when the speed changes. The two cases are told apart by what follows.
 * After a seek the emptied queue is refilled in a burst; where sound simply keeps arriving at
 * the pace it is played, the queue was never emptied and its length is carried over.
 */
class AudioAnalyzer(val sampleRate: Int, val channels: Int) {
    private val fft = Fft(FFT_SIZE)
    private val hann = FloatArray(FFT_SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (FFT_SIZE - 1))).toFloat() }
    private val windowGain = hann.sum()
    private val mono = FloatArray(FFT_SIZE)
    private val re = FloatArray(FFT_SIZE)
    private val im = FloatArray(FFT_SIZE)
    private val magnitude = FloatArray(FFT_SIZE / 2 + 1)
    private val previous = FloatArray(BANDS)
    private var filled = 0

    // How each band reads the spectrum: the bins it spans, or for a band narrower than one
    // bin, the two bins either side of its centre and how far between them it lies.
    private val firstBin = IntArray(BANDS)
    private val lastBin = IntArray(BANDS)
    private val between = FloatArray(BANDS)
    private val tiltDb = FloatArray(BANDS)

    /** 0 for a bass band, 1 for the middle, 2 for treble. */
    private val region = IntArray(BANDS)

    private val ring = Array(RING) { AnalysisFrame() }

    @Volatile
    private var published = 0L

    // The clock, touched only by the feeding thread.
    private var anchored = false
    private var playNanos = 0.0
    private var stepNanos = 1e9 / sampleRate
    private var lastFeedNanos = 0L
    private var leadNanos = 0L

    /** After a reset: the queue length to restore if no refill follows, and until when to wait for one. */
    private var carryNanos = 0L
    private var checkUntilNanos = 0L
    private var checking = false

    init {
        val binHz = sampleRate.toFloat() / FFT_SIZE
        val top = FFT_SIZE / 2 - 1
        for (band in 0 until BANDS) {
            val low = bandLowHz(band)
            val high = bandHighHz(band)
            val first = (low / binHz).toInt() + 1
            val last = (high / binHz).toInt()
            if (last >= first) {
                firstBin[band] = min(first, top)
                lastBin[band] = min(last, top)
                between[band] = -1f
            } else {
                val centre = sqrt(low * high) / binHz
                firstBin[band] = min(centre.toInt(), top - 1)
                lastBin[band] = firstBin[band] + 1
                between[band] = (centre - firstBin[band]).coerceIn(0f, 1f)
            }
            // Music carries less energy the higher it goes; this brings the top up to match the eye's expectation.
            tiltDb[band] = TILT_DB_PER_OCTAVE * log2(sqrt(low * high) / 1000f)
            region[band] = when {
                bandCentreHz(band) < BASS_TOP_HZ -> 0
                bandCentreHz(band) < MID_TOP_HZ -> 1
                else -> 2
            }
        }
    }

    /** Feeds interleaved samples (−1 to 1) that arrived at [wallNanos], played at [speed] times normal speed. */
    fun feed(samples: FloatArray, frames: Int, wallNanos: Long, speed: Float) {
        beginBlock(wallNanos, speed)
        if (channels == 1) {
            for (i in 0 until frames) push(samples[i])
        } else {
            var at = 0
            for (i in 0 until frames) {
                push((samples[at] + samples[at + 1]) * 0.5f)
                at += channels
            }
        }
        endBlock(wallNanos)
    }

    /** Starts a run of [push] calls for sound that arrived at [wallNanos]. */
    fun beginBlock(wallNanos: Long, speed: Float) {
        if (!anchored) {
            playNanos = wallNanos.toDouble()
            anchored = true
            checking = carryNanos > 0
            checkUntilNanos = wallNanos + CHECK_NANOS
        } else if (wallNanos - lastFeedNanos > GAP_NANOS) {
            // Nothing arrived for a while: playback was paused. What arrives now waits behind what was queued then.
            playNanos = wallNanos.toDouble() + leadNanos.coerceIn(0, MAX_LEAD_NANOS)
        }
        stepNanos = 1e9 / (sampleRate * speed.coerceIn(0.25f, 4f))
    }

    /** One sample, already mixed to a single channel. */
    fun push(sample: Float) {
        mono[filled++] = sample
        playNanos += stepNanos
        if (filled == FFT_SIZE) {
            analyse(playNanos.toLong())
            filled = 0
        }
    }

    fun endBlock(wallNanos: Long) {
        lastFeedNanos = wallNanos
        val lead = playNanos - wallNanos
        // Held within what a player can really have queued, so an error cannot grow without limit.
        if (lead > MAX_LEAD_NANOS) playNanos = wallNanos.toDouble() + MAX_LEAD_NANOS
        if (lead < 0) playNanos = wallNanos.toDouble()
        if (checking) {
            if (playNanos - wallNanos >= BURST_NANOS) {
                // The queue is being refilled from empty: this was a seek.
                checking = false
                carryNanos = 0
            } else if (wallNanos >= checkUntilNanos) {
                // Sound kept arriving only as fast as it is played: nothing was thrown away.
                playNanos = wallNanos + (playNanos - wallNanos + carryNanos).coerceAtMost(MAX_LEAD_NANOS.toDouble())
                checking = false
                carryNanos = 0
            }
        }
        leadNanos = (playNanos - wallNanos).toLong()
    }

    /**
     * Notes that [frames] samples arrived without looking at them. The clock stays right, so
     * the first frame analysed when someone starts looking is stamped correctly.
     */
    fun skip(frames: Int, wallNanos: Long, speed: Float) {
        beginBlock(wallNanos, speed)
        playNanos += stepNanos * frames
        filled = 0
        endBlock(wallNanos)
    }

    /**
     * The player flushed its processing: after a seek (what was queued is gone and the next
     * sound is heard at once) or between tracks and on a speed change (nothing is gone). Which
     * it was shows in the sound that follows; see the class description.
     */
    fun reset() {
        filled = 0
        previous.fill(0f)
        if (anchored) carryNanos = leadNanos.coerceIn(0, MAX_LEAD_NANOS)
        anchored = false
        checking = false
        leadNanos = 0
    }

    /** When the newest frame is heard; 0 before there is one. */
    fun latestTimeNanos(): Long {
        val latest = published
        return if (latest == 0L) 0 else ring[((latest - 1) % RING).toInt()].timeNanos
    }

    /**
     * Copies into [into] the frame being heard at [atNanos]. False when there is none: nothing
     * has been heard yet, or the last sound ended more than a moment ago.
     */
    fun read(atNanos: Long, into: AnalysisFrame): Boolean {
        val latest = published
        var index = latest
        // The oldest slot is left alone: the writer may be about to reuse it.
        while (index > 0 && latest - index < RING - 1) {
            val frame = ring[((index - 1) % RING).toInt()]
            if (frame.sequence == index) {
                val time = frame.timeNanos
                if (time <= atNanos) {
                    if (atNanos - time > STALE_NANOS) return false
                    into.copyFrom(frame)
                    // Unchanged while it was copied, so the copy is whole.
                    return frame.sequence == index
                }
            }
            index--
        }
        return false
    }

    private fun analyse(timeNanos: Long) {
        val number = published + 1
        val frame = ring[((number - 1) % RING).toInt()]
        frame.sequence = 0

        var sumSquares = 0f
        var peak = 0f
        for (i in 0 until FFT_SIZE) {
            val sample = mono[i]
            sumSquares += sample * sample
            val size = if (sample < 0) -sample else sample
            if (size > peak) peak = size
            re[i] = sample * hann[i]
            im[i] = 0f
        }
        frame.level = sqrt(sumSquares / FFT_SIZE).coerceAtMost(1f)
        frame.peak = peak.coerceAtMost(1f)

        val group = FFT_SIZE / WAVE_POINTS
        for (point in 0 until WAVE_POINTS) {
            var sum = 0f
            val start = point * group
            for (i in start until start + group) sum += mono[i]
            frame.wave[point] = sum / group
        }

        fft.transform(re, im)
        for (bin in 0..FFT_SIZE / 2) {
            val k = if (bin == FFT_SIZE / 2) bin - 1 else bin
            magnitude[bin] = 2f * sqrt(re[k] * re[k] + im[k] * im[k]) / windowGain
        }

        var flux = 0f
        var bass = 0f
        var mid = 0f
        var treble = 0f
        for (band in 0 until BANDS) {
            var amplitude = 0f
            if (between[band] >= 0f) {
                val low = magnitude[firstBin[band]]
                amplitude = low + (magnitude[lastBin[band]] - low) * between[band]
            } else {
                for (bin in firstBin[band]..lastBin[band]) if (magnitude[bin] > amplitude) amplitude = magnitude[bin]
            }
            val value = if (amplitude <= SILENCE) {
                0f
            } else {
                ((20f * log10(amplitude) + tiltDb[band] - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)
            }
            frame.bands[band] = value
            val rise = value - previous[band]
            if (rise > 0f) flux += rise
            previous[band] = value
            when (region[band]) {
                0 -> if (value > bass) bass = value
                1 -> if (value > mid) mid = value
                else -> if (value > treble) treble = value
            }
        }
        frame.bass = bass
        frame.mid = mid
        frame.treble = treble
        frame.onset = (flux / BANDS * ONSET_GAIN).coerceIn(0f, 1f)
        frame.timeNanos = timeNanos

        // The sequence is written last and is volatile: a reader that sees it sees the whole frame.
        frame.sequence = number
        published = number
    }

    companion object {
        const val FFT_SIZE = 1024
        const val BANDS = 48
        const val WAVE_POINTS = 128
        private const val RING = 96
        private const val MIN_HZ = 40f
        private const val MAX_HZ = 16_000f
        private const val FLOOR_DB = -60f
        private const val TILT_DB_PER_OCTAVE = 3f
        private const val SILENCE = 1e-6f
        private const val BASS_TOP_HZ = 250f
        private const val MID_TOP_HZ = 4_000f
        private const val ONSET_GAIN = 6f
        private const val GAP_NANOS = 300_000_000L
        private const val CHECK_NANOS = 200_000_000L
        private const val BURST_NANOS = 150_000_000L
        private const val MAX_LEAD_NANOS = 1_000_000_000L
        private const val STALE_NANOS = 500_000_000L

        /** The lowest frequency band [band] covers. Bands are equal steps in pitch from 40 Hz to 16 kHz. */
        fun bandLowHz(band: Int): Float = MIN_HZ * (MAX_HZ / MIN_HZ).pow(band / BANDS.toFloat())

        fun bandHighHz(band: Int): Float = bandLowHz(band + 1)

        fun bandCentreHz(band: Int): Float = sqrt(bandLowHz(band) * bandHighHz(band))
    }
}

/**
 * Turns the jumpy figures of successive frames into movement fit to look at: values rise
 * quickly, fall more slowly, and each leaves a peak mark that hangs for a moment before it
 * drops. One per thing drawn; stepped once per screen frame.
 */
class VisualizerSmoother(val count: Int) {
    val values = FloatArray(count)
    val peaks = FloatArray(count)
    private val hold = FloatArray(count)

    /**
     * Moves towards [target] (null means silence) over [dtSeconds]. [smoothing] is 0 (lively)
     * to 1 (calm); [sensitivity] multiplies the input before it is held to 0–1.
     */
    fun step(target: FloatArray?, dtSeconds: Float, smoothing: Float, sensitivity: Float) {
        val calm = smoothing.coerceIn(0f, 1f)
        val dt = dtSeconds.coerceIn(0f, 0.25f)
        val rise = 1f - exp(-dt / (RISE_SECONDS + RISE_EXTRA * calm))
        val fall = 1f - exp(-dt / (FALL_SECONDS + FALL_EXTRA * calm))
        for (i in 0 until count) {
            val wanted = if (target == null) 0f else (target[i] * sensitivity).coerceIn(0f, 1f)
            val value = values[i] + (wanted - values[i]) * (if (wanted > values[i]) rise else fall)
            values[i] = value
            if (value >= peaks[i]) {
                peaks[i] = value
                hold[i] = PEAK_HOLD_SECONDS
            } else if (hold[i] > 0f) {
                hold[i] -= dt
            } else {
                peaks[i] = max(value, peaks[i] - PEAK_FALL_PER_SECOND * dt)
            }
        }
    }

    /** True when there is nothing left to draw, so drawing can stop until sound returns. */
    fun isSettled(): Boolean {
        for (i in 0 until count) if (values[i] > SETTLED || peaks[i] > SETTLED) return false
        return true
    }

    private companion object {
        const val RISE_SECONDS = 0.01f
        const val RISE_EXTRA = 0.05f
        const val FALL_SECONDS = 0.08f
        const val FALL_EXTRA = 0.5f
        const val PEAK_HOLD_SECONDS = 0.35f
        const val PEAK_FALL_PER_SECOND = 1.2f
        const val SETTLED = 0.002f
    }
}

object VisualizerBars {
    /** Fills the first [count] places of [into] from [bands]: each bar shows the strongest band it covers. */
    fun resample(bands: FloatArray, into: FloatArray, count: Int) {
        val source = bands.size
        for (bar in 0 until count) {
            val start = (bar.toLong() * source / count).toInt()
            val end = max(start + 1, ((bar + 1).toLong() * source / count).toInt())
            var strongest = 0f
            for (i in start until min(end, source)) if (bands[i] > strongest) strongest = bands[i]
            into[bar] = strongest
        }
    }
}

/** Where on the Now Playing screen a visualizer is drawn. */
enum class VisualizerPlacement { NONE, STRIP, BACKDROP, ARTWORK }

/** The visualizers. [key] is what gets saved; never rename one. */
enum class VisualizerStyle(val key: String, val label: String, val placement: VisualizerPlacement) {
    OFF("off", "Off", VisualizerPlacement.NONE),
    SPECTRUM("spectrum", "Frequency spectrum", VisualizerPlacement.STRIP),
    DIGITAL("digital", "Digital bars", VisualizerPlacement.STRIP),
    WAVEFORM("waveform", "Waveform", VisualizerPlacement.STRIP),
    CIRCULAR("circular", "Circular spectrum", VisualizerPlacement.BACKDROP),
    RADIAL_WAVE("radial_wave", "Radial waveform", VisualizerPlacement.BACKDROP),
    PULSE("pulse", "Audio pulse", VisualizerPlacement.BACKDROP),
    AMBIENT_LIGHT("ambient_light", "Bass-reactive light", VisualizerPlacement.BACKDROP),
    PULSING_ARTWORK("pulsing_artwork", "Pulsating artwork", VisualizerPlacement.ARTWORK),
    CYBERNETIC("cybernetic", "Cybernetic", VisualizerPlacement.STRIP),
    PARTICLES("particles", "Particles", VisualizerPlacement.BACKDROP),
    VINYL("vinyl", "Rotating vinyl", VisualizerPlacement.BACKDROP),
    LIGHT_WAVES("light_waves", "Light waves", VisualizerPlacement.STRIP),
    ;

    companion object {
        fun fromKey(key: String?): VisualizerStyle = entries.firstOrNull { it.key == key } ?: OFF
    }
}
