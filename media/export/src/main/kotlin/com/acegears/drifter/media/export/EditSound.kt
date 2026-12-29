package com.acegears.drifter.media.export

import com.acegears.drifter.core.common.AudioPart
import com.acegears.drifter.core.common.AudioSources
import com.acegears.drifter.core.common.JoinedPeaks
import com.acegears.drifter.core.common.JoinedSource
import com.acegears.drifter.core.common.PcmSource
import com.acegears.drifter.core.common.PeaksPart
import com.acegears.drifter.core.common.SourcePart
import com.acegears.drifter.core.common.WaveformPeaks
import java.io.IOException

/**
 * The decoded files an edit is made of, as the one sound its pieces count frames in: the
 * files one after another, each brought to the edit's rate and channels as it is read. A
 * single file in the edit's own format is read as it is.
 */
class EditSound(val parts: List<AudioPart>, val decoded: List<DecodedAudio>, val sampleRate: Int, val channels: Int) {
    val frames: Long = AudioSources.frames(parts, sampleRate)

    /** The outline of the whole, for drawing. */
    val peaks: WaveformPeaks = JoinedPeaks.of(decoded.map { PeaksPart(it.peaks, it.frames, it.sampleRate) }, sampleRate)

    /** A reader over the whole. Each user (player, exporter, analysis) opens its own and closes it. */
    fun openSource(): OpenedSound {
        val files = ArrayList<FilePcmSource>(decoded.size)
        try {
            decoded.forEach { files += it.openSource() }
        } catch (error: IOException) {
            files.forEach { it.close() }
            throw error
        }
        val only = decoded.singleOrNull()
        val source: PcmSource = if (only != null && only.sampleRate == sampleRate && only.channels == channels) {
            files[0]
        } else {
            JoinedSource(decoded.mapIndexed { index, part -> SourcePart(files[index], part.sampleRate) }, sampleRate, channels)
        }
        return OpenedSound(source, files)
    }
}

/** An [EditSound] being read. Close it when done. Not for two threads at once. */
class OpenedSound(private val source: PcmSource, private val files: List<FilePcmSource>) : PcmSource by source, AutoCloseable {
    override fun close() = files.forEach { it.close() }
}

sealed interface EditSoundResult {
    data class Ok(val sound: EditSound) : EditSoundResult
    data class Failed(val message: String) : EditSoundResult
}

/**
 * Opens every file of [parts], decoding those not in working storage yet, and checks that
 * each still decodes to exactly what the edit was made from: an edit only fits those samples.
 */
suspend fun PcmStore.openEdit(parts: List<AudioPart>, sampleRate: Int, channels: Int, onProgress: (Float) -> Unit = {}): EditSoundResult {
    if (parts.isEmpty()) return EditSoundResult.Failed("This project has no source sound.")
    val decoded = ArrayList<DecodedAudio>(parts.size)
    parts.forEachIndexed { index, part ->
        val audio = when (val opened = open(part.uri) { fraction -> onProgress((index + fraction) / parts.size) }) {
            is DecodeResult.Failed -> return EditSoundResult.Failed(if (parts.size == 1) opened.message else "\"${part.name}\": ${opened.message}")
            is DecodeResult.Ok -> opened.audio
        }
        if (audio.frames != part.frames || audio.channels != part.channels || audio.sampleRate != part.sampleRate) {
            return EditSoundResult.Failed(
                if (parts.size == 1) {
                    "The source file has changed since this project was made, so its edits no longer fit it."
                } else {
                    "\"${part.name}\" has changed since this project was made, so the project's edits no longer fit it."
                },
            )
        }
        decoded += audio
    }
    return EditSoundResult.Ok(EditSound(parts, decoded, sampleRate, channels))
}
