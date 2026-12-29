package com.acegears.drifter.core.common

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One stretch of text handed to the speech engine, and the silence that follows it. */
data class SpeechChunk(val text: String, val pauseAfterMs: Long)

/** How text is spoken. One is the engine's normal rate, pitch and loudness. */
data class SpeechSettings(
    val rate: Float = 1f,
    val pitch: Float = 1f,
    val volume: Float = 1f,
    /** Silence between paragraphs. */
    val paragraphPauseMs: Long = 600,
) {
    fun sanitized(): SpeechSettings = SpeechSettings(
        rate = (if (rate.isNaN()) 1f else rate).coerceIn(MIN_RATE, MAX_RATE),
        pitch = (if (pitch.isNaN()) 1f else pitch).coerceIn(MIN_PITCH, MAX_PITCH),
        volume = (if (volume.isNaN()) 1f else volume).coerceIn(0f, 1f),
        paragraphPauseMs = paragraphPauseMs.coerceIn(0, MAX_PAUSE_MS),
    )

    companion object {
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2f
        const val MAX_PAUSE_MS = 5_000L
    }
}

/** Prepares typed text for a speech engine, which accepts only so many characters at a time. */
object SpeechText {
    private val blankLines = Regex("\\n\\s*\\n")
    private val whitespace = Regex("\\s+")
    private val sentenceEnd = Regex("(?<=[.!?…。！？])\\s+")

    /**
     * Splits [text] into paragraphs (at empty lines) and each paragraph into pieces of at most
     * [maxChars], cut between sentences where possible, then between words, and inside a
     * word only when a single word is longer than the limit. Every paragraph but the last is
     * followed by [paragraphPauseMs] of silence.
     */
    fun chunks(text: String, maxChars: Int, paragraphPauseMs: Long): List<SpeechChunk> {
        val limit = max(1, maxChars)
        val paragraphs = text.replace("\r\n", "\n").replace('\r', '\n')
            .split(blankLines)
            .map { it.replace(whitespace, " ").trim() }
            .filter { it.isNotEmpty() }
        val result = ArrayList<SpeechChunk>()
        paragraphs.forEachIndexed { index, paragraph ->
            val pieces = pieces(paragraph, limit)
            val pause = if (index < paragraphs.lastIndex) max(0, paragraphPauseMs) else 0
            pieces.forEachIndexed { at, piece -> result += SpeechChunk(piece, if (at == pieces.lastIndex) pause else 0) }
        }
        return result
    }

    private fun pieces(paragraph: String, limit: Int): List<String> {
        if (paragraph.length <= limit) return listOf(paragraph)
        val out = ArrayList<String>()
        pack(paragraph.split(sentenceEnd), limit, out) { sentence -> pack(sentence.split(' '), limit, out) { word -> out += word.chunked(limit) } }
        return out
    }

    /** Joins [parts] with spaces into runs no longer than [limit]; a part that is itself too long goes to [tooLong]. */
    private fun pack(parts: List<String>, limit: Int, out: MutableList<String>, tooLong: (String) -> Unit) {
        var current = ""
        for (part in parts) {
            if (part.isEmpty()) continue
            when {
                part.length > limit -> {
                    if (current.isNotEmpty()) out += current
                    current = ""
                    tooLong(part)
                }
                current.isEmpty() -> current = part
                current.length + 1 + part.length <= limit -> current = "$current $part"
                else -> {
                    out += current
                    current = part
                }
            }
        }
        if (current.isNotEmpty()) out += current
    }
}

object SpeechAudio {
    /** The size of [pauseMs] of silence in 16-bit sound: whole frames only. */
    fun silenceBytes(pauseMs: Long, sampleRate: Int, channels: Int): Long =
        max(0, pauseMs) * sampleRate / 1000 * channels * 2
}

/** A voice as the phone's speech engine describes it. */
data class RawVoice(
    val name: String,
    val localeTag: String,
    /** The language in words, for example "English (United States)". */
    val language: String,
    /** The engine makes this voice on its maker's servers: the text would leave the phone. */
    val needsNetwork: Boolean,
    /** The voice's data has not been downloaded to the phone. */
    val notInstalled: Boolean,
)

/** A voice Drifter offers. [id] is the engine's own name for it; [label] is what is shown. */
data class SpeechVoice(val id: String, val localeTag: String, val language: String, val label: String)

data class VoiceOffer(val voices: List<SpeechVoice>, val onlineLeftOut: Int, val notInstalledLeftOut: Int) {
    val languages: List<String> get() = voices.map { it.language }.distinct()
}

/** Which of the engine's voices are offered. Only voices that work on the phone itself, without a network, are. */
object SpeechVoices {
    fun offer(raw: List<RawVoice>): VoiceOffer {
        val usable = raw.filter { !it.needsNetwork && !it.notInstalled }
            .distinctBy { it.name }
            .sortedWith(compareBy({ it.language }, { it.name }))
        val numbers = HashMap<String, Int>()
        val voices = usable.map { voice ->
            val number = (numbers[voice.language] ?: 0) + 1
            numbers[voice.language] = number
            // Engines name voices in code ("en-us-x-sfg-local"); a number says more.
            SpeechVoice(voice.name, voice.localeTag, voice.language, "Voice $number")
        }
        return VoiceOffer(voices, raw.count { it.needsNetwork }, raw.count { it.notInstalled && !it.needsNetwork })
    }

    /** The voice to use: the one asked for, else the engine's own choice, else one for the phone's language, else any. */
    fun pick(offer: VoiceOffer, wanted: String?, engineDefault: String?, deviceLocaleTag: String): SpeechVoice? {
        val voices = offer.voices
        val language = deviceLocaleTag.substringBefore('-')
        return voices.firstOrNull { it.id == wanted }
            ?: voices.firstOrNull { it.id == engineDefault }
            ?: voices.firstOrNull { it.localeTag.equals(deviceLocaleTag, ignoreCase = true) }
            ?: voices.firstOrNull { it.localeTag.substringBefore('-').equals(language, ignoreCase = true) }
            ?: voices.firstOrNull()
    }
}

/** The sums behind the screen recorder's settings. */
object CapturePlan {
    const val MIN_SCREEN_BITRATE = 500_000
    const val MAX_SCREEN_BITRATE = 40_000_000
    private val SHORT_SIDES = listOf(1080, 720, 480)

    /** The recorded picture size: the screen's shape, its shorter side [shortSide] (0 keeps the screen's size), even numbers, never enlarged. */
    fun screenSize(displayWidth: Int, displayHeight: Int, shortSide: Int): FrameSize {
        val short = min(displayWidth, displayHeight)
        if (shortSide <= 0 || short <= 0 || shortSide >= short) return FrameSize(evenDown(displayWidth), evenDown(displayHeight))
        val scale = shortSide.toDouble() / short
        return FrameSize(even(displayWidth * scale), even(displayHeight * scale))
    }

    /** Sizes that can be chosen: 0 (the screen's own size) and every standard size below it. */
    fun screenShortSides(displayWidth: Int, displayHeight: Int): List<Int> {
        val short = min(displayWidth, displayHeight)
        return listOf(0) + SHORT_SIDES.filter { it < short }
    }

    /** Screens sharper than full HD start at full HD: many phones' encoders refuse more. */
    fun defaultScreenShortSide(displayWidth: Int, displayHeight: Int): Int =
        if (min(displayWidth, displayHeight) > 1080) 1080 else 0

    /** Frame rates on offer for a screen that redraws [refreshRate] times a second. */
    fun frameRates(refreshRate: Float): List<Int> = if (refreshRate >= 59.5f) listOf(30, 60) else listOf(30)

    fun screenBitrate(width: Int, height: Int, frameRate: Int, quality: ExportQuality): Int {
        val atThirty = ExportPlan.videoBitrate(width, height, VideoCodec.H264, quality).toLong()
        return (atThirty * frameRate / 30).coerceIn(MIN_SCREEN_BITRATE.toLong(), MAX_SCREEN_BITRATE.toLong()).toInt()
    }

    private fun even(value: Double): Int = max(2, (value / 2).roundToInt() * 2)

    private fun evenDown(value: Int): Int = max(2, value - value % 2)
}

/**
 * How long a recording has run, not counting the time it was paused. Times are whatever
 * steady clock the caller uses, in milliseconds.
 */
data class RecordingClock(val startedAt: Long, val pausedAt: Long? = null, val pausedTotalMs: Long = 0) {
    fun pause(now: Long): RecordingClock = if (pausedAt != null) this else copy(pausedAt = now)

    fun resume(now: Long): RecordingClock =
        if (pausedAt == null) this else copy(pausedAt = null, pausedTotalMs = pausedTotalMs + (now - pausedAt))

    fun elapsed(now: Long): Long = ((pausedAt ?: now) - startedAt - pausedTotalMs).coerceAtLeast(0)
}
