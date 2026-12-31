package com.acegears.drifter.media.export

import com.acegears.drifter.core.common.AudioPart
import com.acegears.drifter.core.common.AudioSources
import com.acegears.drifter.core.common.JoinedPeaks
import com.acegears.drifter.core.common.JoinedSource
import com.acegears.drifter.core.common.PcmSource
import com.acegears.drifter.core.common.PeaksPart
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.SourcePart
import com.acegears.drifter.core.common.WaveformPeaks
import java.io.IOException

/**
 * The decoded files an edit is made of, as the one sound its pieces count frames in: the
 * files one after another, each brought to the edit's rate and channels as it is read. A
 * single file in the edit's own format is read as it is.
 */
class EditSound(
    val parts: List<AudioPart>,
    val decoded: List<DecodedAudio>,
    val sampleRate: Int,
    val channels: Int,
    /** The sound mixed under the edit, when it has one, and its decoded form. */
    val underPart: AudioPart? = null,
    val underDecoded: DecodedAudio? = null,
) {
    val frames: Long = AudioSources.frames(parts, sampleRate)

    /** The outline of the whole, for drawing. */
    val peaks: WaveformPeaks = JoinedPeaks.of(decoded.map { PeaksPart(it.peaks, it.frames, it.sampleRate) }, sampleRate)

    /** A reader over the whole. Each user (player, exporter, analysis) opens its own and closes it. */
    fun openSource(): OpenedSound {
        val files = ArrayList<FilePcmSource>(decoded.size + 1)
        var below: FilePcmSource? = null
        try {
            decoded.forEach { files += it.openSource() }
            below = underDecoded?.openSource()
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
        // The sound under the edit is read at the edit's rate and channels, like a joined file.
        val under = if (below == null || underDecoded == null) null else JoinedSource(listOf(SourcePart(below, underDecoded.sampleRate)), sampleRate, channels)
        return OpenedSound(source, under, files + listOfNotNull(below))
    }
}

/** An [EditSound] being read. Close it when done. Not for two threads at once. */
class OpenedSound(private val source: PcmSource, val under: PcmSource?, private val files: List<FilePcmSource>) : PcmSource by source, AutoCloseable {
    override fun close() = files.forEach { it.close() }
}

sealed interface EditSoundResult {
    data class Ok(val sound: EditSound) : EditSoundResult

    /** [part] is the file that could not be used, when one file is the reason: it can be chosen again ([relink]). */
    data class Failed(val message: String, val part: AudioPart? = null) : EditSoundResult
}

/**
 * Opens every file of [parts], decoding those not in working storage yet, and checks that
 * each still decodes to exactly what the edit was made from: an edit only fits those samples.
 */
suspend fun PcmStore.openEdit(
    parts: List<AudioPart>,
    sampleRate: Int,
    channels: Int,
    under: AudioPart? = null,
    onProgress: (Float) -> Unit = {},
): EditSoundResult {
    if (parts.isEmpty()) return EditSoundResult.Failed("This project has no source sound.")
    val all = parts + listOfNotNull(under)
    val decoded = ArrayList<DecodedAudio>(all.size)
    all.forEachIndexed { index, part ->
        val audio = when (val opened = open(part.uri) { fraction -> onProgress((index + fraction) / all.size) }) {
            is DecodeResult.Failed -> return EditSoundResult.Failed(if (all.size == 1) opened.message else "\"${part.name}\": ${opened.message}", part)
            is DecodeResult.Ok -> opened.audio
        }
        if (audio.frames != part.frames || audio.channels != part.channels || audio.sampleRate != part.sampleRate) {
            return EditSoundResult.Failed(
                if (all.size == 1) {
                    "The source file has changed since this project was made, so its edits no longer fit it."
                } else {
                    "\"${part.name}\" has changed since this project was made, so the project's edits no longer fit it."
                },
                part,
            )
        }
        decoded += audio
    }
    return EditSoundResult.Ok(EditSound(parts, decoded.take(parts.size), sampleRate, channels, under, if (under == null) null else decoded.last()))
}

sealed interface RelinkResult {
    /** The project naming the chosen file; not saved yet. */
    data class Ok(val project: Project) : RelinkResult
    data class Refused(val message: String) : RelinkResult
}

/**
 * [project] with the file [part] names found again at [uri]. The chosen file is decoded and
 * taken only when it is exactly the sound the edit was made from (rate, channels, frames);
 * otherwise the project is left as it is and the reason is given. The file is only read.
 */
suspend fun PcmStore.relink(
    project: Project,
    part: AudioPart,
    uri: String,
    name: String,
    onProgress: (Float) -> Unit = {},
): RelinkResult {
    val audio = when (val opened = open(uri, onProgress)) {
        is DecodeResult.Failed -> return RelinkResult.Refused(opened.message)
        is DecodeResult.Ok -> opened.audio
    }
    AudioSources.misfit(part, audio.sampleRate, audio.channels, audio.frames)?.let { return RelinkResult.Refused(it) }
    return RelinkResult.Ok(AudioSources.relinked(project, part, uri, name.ifBlank { part.name }))
}
