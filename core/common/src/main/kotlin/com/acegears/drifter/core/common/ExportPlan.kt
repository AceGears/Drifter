package com.acegears.drifter.core.common

import com.acegears.drifter.core.common.mp3.Mp3Encoder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The sums behind the export screen: sizes on offer, output dimensions, bitrates and the size estimate. */
object ExportPlan {
    const val MIN_VIDEO_BITRATE = 300_000
    const val MAX_VIDEO_BITRATE = 80_000_000
    val AUDIO_BITRATES_KBPS = listOf(96, 128, 192, 256, 320)

    private val SHORT_SIDES = listOf(2160, 1440, 1080, 720, 480)
    private const val ASSUMED_FRAME_RATE = 30
    private const val MAX_LONG_SIDE = 3840
    const val PREVIEW_LONG_SIDE = 1280

    /** Sizes that can be chosen for a source: 0 (keep the source size) and every standard size below it. */
    fun shortSides(sourceWidth: Int, sourceHeight: Int): List<Int> {
        val short = min(sourceWidth, sourceHeight)
        return listOf(0) + SHORT_SIDES.filter { it < short }
    }

    fun shortSideLabel(shortSide: Int): String = when (shortSide) {
        0 -> "Same as the source"
        2160 -> "4K (2160p)"
        else -> "${shortSide}p"
    }

    /** The exported picture size: the source's shape, its shorter side [shortSide], even numbers, never enlarged. */
    fun outputSize(sourceWidth: Int, sourceHeight: Int, shortSide: Int): Pair<Int, Int> {
        val short = min(sourceWidth, sourceHeight)
        if (shortSide <= 0 || short <= 0 || shortSide >= short) return sourceWidth to sourceHeight
        val scale = shortSide.toDouble() / short
        return even(sourceWidth * scale) to even(sourceHeight * scale)
    }

    /** A target bitrate in bits per second, from picture size, codec and quality. */
    fun videoBitrate(width: Int, height: Int, codec: VideoCodec, quality: ExportQuality): Int {
        // Thousandths of a bit per pixel per frame; H.265 needs roughly 60 % of H.264's bits.
        val bitsPerPixel = when (quality) {
            ExportQuality.LOW -> 50L
            ExportQuality.MEDIUM -> 100L
            ExportQuality.HIGH -> 160L
        }
        var bitrate = width.toLong() * height * ASSUMED_FRAME_RATE * bitsPerPixel / 1000
        if (codec == VideoCodec.H265) bitrate = bitrate * 60 / 100
        return bitrate.coerceIn(MIN_VIDEO_BITRATE.toLong(), MAX_VIDEO_BITRATE.toLong()).toInt()
    }

    /** A rough output size. Real files differ: encoders treat the bitrate as a target, not a promise. */
    fun estimateBytes(durationMs: Long, videoBitsPerSecond: Int, audioBitsPerSecond: Int): Long {
        val bits = (videoBitsPerSecond.toLong() + audioBitsPerSecond) * max(0, durationMs) / 1000
        return bits / 8 * 102 / 100
    }

    /**
     * The one picture size every clip of [project] is fitted into, or null when there is a
     * single clip kept in its own shape (it is then exported as it is, or only made smaller).
     *
     * The shape is the one chosen, or the first clip's. The size is that of the largest clip,
     * or the smaller size chosen. Sides are even numbers, as encoders require, and the longer
     * side is held to [MAX_LONG_SIDE].
     */
    fun canvas(project: Project): FrameSize? {
        val shape = project.video.shape
        // One clip shown as it is in its file needs no canvas: it can be handed over untouched.
        val lone = project.clips.size == 1 && shape == CanvasShape.ORIGINAL
        if (project.clips.isEmpty() || (lone && ClipLook.isUntouched(project.clips[0]))) return null
        // A clip counts at the size it is shown at: cropped and turned.
        val known = project.clips.mapNotNull(ClipLook::shownSize)
        // Clips whose picture size is not known are treated as full HD rather than as nothing.
        val first = known.firstOrNull() ?: FrameSize(1920, 1080)
        val largest = known.maxOfOrNull { min(it.width, it.height) } ?: 1080
        val chosen = project.video.shortSide
        val short = if (chosen in 1 until largest) chosen else largest
        val across = if (shape == CanvasShape.ORIGINAL) first.width else shape.widthUnits
        val down = if (shape == CanvasShape.ORIGINAL) first.height else shape.heightUnits
        var width = if (across >= down) short.toDouble() * across / down else short.toDouble()
        var height = if (across >= down) short.toDouble() else short.toDouble() * down / across
        val long = max(width, height)
        if (long > MAX_LONG_SIDE) {
            width = width * MAX_LONG_SIDE / long
            height = height * MAX_LONG_SIDE / long
        }
        return FrameSize(even(width), even(height))
    }

    /**
     * The frame the editor's preview is drawn in: the export's canvas, or the one clip as it
     * is shown, with the same shape but no longer than [maxLongSide] on its long side (a
     * preview need not be drawn at full size). Never enlarged; even sides.
     */
    fun previewFrame(project: Project, maxLongSide: Int = PREVIEW_LONG_SIDE): FrameSize {
        val full = canvas(project) ?: project.clips.firstOrNull()?.let(ClipLook::shownSize) ?: FrameSize(1920, 1080)
        val long = max(full.width, full.height)
        if (long <= maxLongSide) return FrameSize(even(full.width.toDouble()), even(full.height.toDouble()))
        return FrameSize(even(full.width.toDouble() * maxLongSide / long), even(full.height.toDouble() * maxLongSide / long))
    }

    /**
     * Sizes that can be chosen for [project]: those below its largest clip. When no clip's
     * size is known, smaller sizes are offered only where the picture is laid out on a canvas
     * anyway (treated as full HD); a lone clip of unknown size can only be kept as it is.
     */
    fun shortSides(project: Project): List<Int> {
        val known = project.clips.mapNotNull(ClipLook::shownSize)
        val largest = known.maxByOrNull { min(it.width, it.height) }
            ?: return if (canvas(project) != null) shortSides(1920, 1080) else listOf(0)
        return shortSides(largest.width, largest.height)
    }

    /** The video bitrate an export of [project] asks the encoder for, judged from its picture size. */
    fun videoBitrate(project: Project): Int {
        canvas(project)?.let { return videoBitrate(it.width, it.height, project.video.codec, project.video.quality) }
        val first = project.clips.firstOrNull() ?: return MIN_VIDEO_BITRATE
        // A source whose picture size is not known is budgeted as 1080p rather than as nothing.
        val shown = ClipLook.shownSize(first) ?: FrameSize(1920, 1080)
        val (width, height) = outputSize(shown.width, shown.height, project.video.shortSide)
        return videoBitrate(width, height, project.video.codec, project.video.quality)
    }

    /** The bit rates a sound file type can be made at; none for the exact types. */
    fun audioBitrates(format: AudioFormat): List<Int> = when (format) {
        AudioFormat.M4A -> AUDIO_BITRATES_KBPS
        AudioFormat.MP3 -> Mp3Encoder.OFFERED_KBPS.toList()
        AudioFormat.WAV, AudioFormat.FLAC -> emptyList()
    }

    /** [kbps] brought to the nearest rate [format] can be made at (the higher of two equally near). */
    fun fitBitrate(format: AudioFormat, kbps: Int): Int {
        val offered = audioBitrates(format)
        if (offered.isEmpty()) return kbps
        var best = offered[0]
        for (option in offered) if (abs(option - kbps) <= abs(best - kbps)) best = option
        return best
    }

    /** Why [project]'s edited sound cannot be saved as the file type chosen, in words; null when it can. */
    fun audioRefusal(project: Project): String? {
        val edit = project.audioEdit ?: return null
        if (project.audio.format != AudioFormat.MP3) return null
        val reason = Mp3Encoder.refusal(edit.sampleRate, edit.channels, fitBitrate(AudioFormat.MP3, project.audio.bitrateKbps)) ?: return null
        return "$reason Choose M4A, FLAC or WAV."
    }

    /** A rough size for the whole export of [project], with its current settings. */
    fun estimateBytes(project: Project): Long {
        val edit = project.audioEdit
        // WAV is exact: two bytes per sample plus its header.
        if (edit != null && project.audio.format == AudioFormat.WAV) return edit.outputFrames * edit.channels * 2 + Wav.HEADER_BYTES
        // FLAC keeps every sample and packs them; music comes out at something over half of WAV.
        if (edit != null && project.audio.format == AudioFormat.FLAC) return edit.outputFrames * edit.channels * 2 * 6 / 10 + Flac.HEADER_BYTES
        val audioOnly = project.output == ExportOutput.AUDIO_ONLY
        val video = if (audioOnly) 0 else videoBitrate(project)
        val audio = if (audioOnly || project.video.includeAudio) project.audio.bitrateKbps * 1000 else 0
        return estimateBytes(project.durationMs, video, audio)
    }

    private fun even(value: Double): Int = max(2, (value / 2).roundToInt() * 2)
}

/** Names for exported files. An export never takes the name of a file that exists. */
object FileNames {
    private const val MAX_LENGTH = 100
    private const val DEFAULT = "Drifter export"
    private val forbidden = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

    /** A name that is safe on Android storage and on a computer's file system. Without an extension. */
    fun sanitize(name: String): String {
        val clean = forbidden.replace(name, " ").replace(Regex("\\s+"), " ").trim(' ', '.').take(MAX_LENGTH).trim(' ', '.')
        return clean.ifEmpty { DEFAULT }
    }

    /** A first suggestion for an export made from [sourceName]. */
    fun suggest(sourceName: String): String {
        val base = sourceName.substringBeforeLast('.', sourceName).trim()
        return if (base.isEmpty()) DEFAULT else sanitize("$base (Drifter)")
    }

    /**
     * The name of a picture saved from a video called [videoTitle] at [positionMs]: the title
     * and the moment to the millisecond ("Holiday at 1.23.456"; hours when there are any), so
     * that neighbouring frames get names of their own. Without an extension.
     */
    fun still(videoTitle: String, positionMs: Long): String {
        val at = positionMs.coerceAtLeast(0)
        val hours = at / 3_600_000
        val minutes = at / 60_000 % 60
        val seconds = at / 1_000 % 60
        val millis = at % 1_000
        val two = { value: Long -> value.toString().padStart(2, '0') }
        val moment = (if (hours > 0) "$hours.${two(minutes)}" else "$minutes") + ".${two(seconds)}.${millis.toString().padStart(3, '0')}"
        val ending = " at $moment"
        val title = forbidden.replace(videoTitle, " ").replace(Regex("\\s+"), " ").trim(' ', '.')
            .take(MAX_LENGTH - ending.length).trim(' ', '.').ifEmpty { "Video" }
        return title + ending
    }

    /** "base.ext", or "base (2).ext", "base (3).ext"… when names in [taken] (compared without case) are in the way. */
    fun unique(base: String, extension: String, taken: Set<String>): String {
        val lower = taken.mapTo(HashSet()) { it.lowercase() }
        var candidate = "$base.$extension"
        var number = 2
        while (candidate.lowercase() in lower) {
            candidate = "$base ($number).$extension"
            number++
        }
        return candidate
    }
}
