package com.acegears.drifter.core.common

import com.acegears.drifter.media.dsp.EffectSettings

sealed interface ProjectDecodeResult {
    data class Ok(val project: Project) : ProjectDecodeResult

    /** Written by a later Drifter. It is left alone, not read approximately. */
    data class NewerFormat(val version: Int) : ProjectDecodeResult

    data class Corrupt(val reason: String) : ProjectDecodeResult
}

/**
 * Turns a [Project] into the text saved in its file and back. The format is versioned:
 * fields this build does not know are ignored, values it does not know fall back to a
 * default, and a file with a higher format number is refused.
 */
object ProjectCodec {
    /** 2 added the Music Editor's `audioEdit` and the audio file type. Format 1 files still open. */
    const val FORMAT = 2

    fun encode(project: Project): String = MiniJson.write(
        linkedMapOf(
            "format" to FORMAT.toLong(),
            "id" to project.id,
            "name" to project.name,
            "kind" to project.kind.name,
            "created" to project.createdAtMs,
            "updated" to project.updatedAtMs,
            "output" to project.output.name,
            "video" to linkedMapOf(
                "shortSide" to project.video.shortSide.toLong(),
                "codec" to project.video.codec.name,
                "quality" to project.video.quality.name,
                "shape" to project.video.shape.name,
                "audio" to project.video.includeAudio,
            ),
            // The details written into an exported sound file; each is left out where there is none.
            "audio" to linkedMapOf<String, Any?>("bitrate" to project.audio.bitrateKbps.toLong(), "format" to project.audio.format.name).apply {
                if (project.audio.tags.title.isNotEmpty()) put("title", project.audio.tags.title)
                if (project.audio.tags.artist.isNotEmpty()) put("artist", project.audio.tags.artist)
                if (project.audio.tags.album.isNotEmpty()) put("album", project.audio.tags.album)
                if (project.audio.cover) put("cover", true)
            },
            "audioEdit" to project.audioEdit?.let { edit ->
                linkedMapOf(
                    "rate" to edit.sampleRate.toLong(),
                    "channels" to edit.channels.toLong(),
                    "frames" to edit.sourceFrames,
                    "tempo" to edit.speed.tempo,
                    "semitones" to edit.speed.semitones,
                    "smooth" to edit.smoothCuts,
                    "tone" to edit.tone.encode(),
                    "under" to edit.under?.let { track ->
                        linkedMapOf(
                            "uri" to track.part.uri,
                            "name" to track.part.name,
                            "rate" to track.part.sampleRate.toLong(),
                            "channels" to track.part.channels.toLong(),
                            "frames" to track.part.frames,
                            "start" to track.startFrame,
                            "level" to track.level,
                            "repeats" to track.repeats,
                            "fades" to track.fades,
                        )
                    },
                    // The files the source is made of, once there is more than the project's one clip.
                    "parts" to edit.parts.map { part ->
                        linkedMapOf("uri" to part.uri, "name" to part.name, "rate" to part.sampleRate.toLong(), "channels" to part.channels.toLong(), "frames" to part.frames)
                    },
                    "markers" to edit.markers.map { marker -> linkedMapOf("at" to marker.frame, "name" to marker.label) },
                    // One row per piece: source start, source end, silence, level at start, level at end, reversed.
                    "segments" to edit.segments.map {
                        listOf(it.sourceStart, it.sourceEnd, it.silence, it.ampStart.toDouble(), it.ampEnd.toDouble(), it.reversed)
                    },
                )
            },
            "clips" to project.clips.map { clip ->
                linkedMapOf(
                    "id" to clip.id,
                    "uri" to clip.sourceUri,
                    "name" to clip.sourceName,
                    "duration" to clip.sourceDurationMs,
                    "start" to clip.startMs,
                    "end" to clip.endMs,
                    "muted" to clip.muted,
                    "width" to clip.width.toLong(),
                    "height" to clip.height.toLong(),
                    "volume" to clip.volume,
                    "fadeIn" to clip.fadeInMs,
                    "fadeOut" to clip.fadeOutMs,
                    "speed" to clip.speed,
                    "turns" to clip.quarterTurns.toLong(),
                    "flipH" to clip.flipHorizontal,
                    "flipV" to clip.flipVertical,
                    "crop" to listOf(clip.crop.left, clip.crop.top, clip.crop.right, clip.crop.bottom),
                    "transition" to listOf(clip.transitionAfter.kind.name, clip.transitionAfter.durationMs),
                    "texts" to clip.texts.map { text ->
                        linkedMapOf(
                            "id" to text.id,
                            "words" to text.words,
                            "from" to text.fromMs,
                            "to" to text.toMs,
                            "x" to text.x,
                            "y" to text.y,
                            "size" to text.size,
                            "colour" to text.colour.toLong(),
                        )
                    },
                )
            },
        ),
    )

    fun decode(text: String): ProjectDecodeResult {
        val root = try {
            MiniJson.parse(text) as? Map<*, *> ?: return ProjectDecodeResult.Corrupt("Not a project file")
        } catch (error: MiniJsonException) {
            return ProjectDecodeResult.Corrupt(error.message ?: "Unreadable")
        }
        val format = root.long("format")?.toInt() ?: return ProjectDecodeResult.Corrupt("No format number")
        if (format > FORMAT) return ProjectDecodeResult.NewerFormat(format)
        val id = root.string("id")?.takeIf { it.isNotBlank() } ?: return ProjectDecodeResult.Corrupt("No project id")
        val rawClips = root["clips"] as? List<*> ?: return ProjectDecodeResult.Corrupt("No clip list")
        val clips = rawClips.map { raw ->
            val clip = raw as? Map<*, *> ?: return ProjectDecodeResult.Corrupt("A clip is unreadable")
            val uri = clip.string("uri")?.takeIf { it.isNotBlank() } ?: return ProjectDecodeResult.Corrupt("A clip has no source")
            ProjectEditor.sanitize(
                Clip(
                    id = clip.string("id") ?: return ProjectDecodeResult.Corrupt("A clip has no id"),
                    sourceUri = uri,
                    sourceName = clip.string("name").orEmpty(),
                    sourceDurationMs = clip.long("duration") ?: 0,
                    startMs = clip.long("start") ?: 0,
                    endMs = clip.long("end") ?: Long.MAX_VALUE,
                    muted = clip["muted"] as? Boolean ?: false,
                    width = clip.long("width")?.toInt() ?: 0,
                    height = clip.long("height")?.toInt() ?: 0,
                    // The clip tools came later; a file without them has every tool at rest.
                    volume = number(clip["volume"]) ?: 1f,
                    fadeInMs = clip.long("fadeIn") ?: 0,
                    fadeOutMs = clip.long("fadeOut") ?: 0,
                    speed = number(clip["speed"]) ?: 1f,
                    quarterTurns = clip.long("turns")?.toInt() ?: 0,
                    flipHorizontal = clip["flipH"] as? Boolean ?: false,
                    flipVertical = clip["flipV"] as? Boolean ?: false,
                    crop = crop(clip["crop"]),
                    transitionAfter = transition(clip["transition"]),
                    texts = texts(clip["texts"]),
                ),
            )
        }
        val kind = enumOr(root.string("kind"), ProjectKind.VIDEO)
        val video = root["video"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val audio = root["audio"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val defaults = VideoExportSettings()
        return ProjectDecodeResult.Ok(
            Project(
                id = id,
                name = root.string("name")?.takeIf { it.isNotBlank() } ?: "Untitled",
                kind = kind,
                createdAtMs = root.long("created") ?: 0,
                updatedAtMs = root.long("updated") ?: 0,
                clips = clips,
                output = enumOr(root.string("output"), if (kind == ProjectKind.AUDIO) ExportOutput.AUDIO_ONLY else ExportOutput.VIDEO),
                video = VideoExportSettings(
                    shortSide = (video.long("shortSide")?.toInt() ?: defaults.shortSide).coerceAtLeast(0),
                    codec = enumOr(video.string("codec"), defaults.codec),
                    quality = enumOr(video.string("quality"), defaults.quality),
                    includeAudio = video["audio"] as? Boolean ?: defaults.includeAudio,
                    shape = enumOr(video.string("shape"), defaults.shape),
                ),
                audio = AudioExportSettings(
                    bitrateKbps = (audio.long("bitrate")?.toInt() ?: 192).coerceIn(32, 512),
                    format = enumOr(audio.string("format"), AudioFormat.M4A),
                    tags = SoundTagWriter.tidy(SoundTags(audio.string("title").orEmpty(), audio.string("artist").orEmpty(), audio.string("album").orEmpty())),
                    cover = audio["cover"] == true,
                ),
                audioEdit = when (val raw = root["audioEdit"]) {
                    null -> null
                    else -> audioEdit(raw) ?: return ProjectDecodeResult.Corrupt("The sound edit is unreadable")
                },
            ),
        )
    }

    private fun audioEdit(raw: Any?): AudioEdit? {
        val map = raw as? Map<*, *> ?: return null
        val rate = map.long("rate")?.toInt()?.takeIf { it in 1..768_000 } ?: return null
        val channels = map.long("channels")?.toInt()?.takeIf { it in 1..2 } ?: return null
        val frames = map.long("frames")?.takeIf { it >= 0 } ?: return null
        val rows = map["segments"] as? List<*> ?: return null
        val segments = rows.map { row ->
            val cells = row as? List<*> ?: return null
            if (cells.size < 6) return null
            val start = cells[0] as? Long ?: return null
            val end = cells[1] as? Long ?: return null
            val silence = cells[2] as? Boolean ?: return null
            // A piece must lie inside the source it points at; silence only needs a length.
            if (start < 0 || end <= start || (!silence && end > frames)) return null
            AudioSegment(
                sourceStart = start,
                sourceEnd = end,
                silence = silence,
                ampStart = number(cells[3])?.coerceIn(0f, AudioEditor.MAX_AMPLITUDE) ?: return null,
                ampEnd = number(cells[4])?.coerceIn(0f, AudioEditor.MAX_AMPLITUDE) ?: return null,
                reversed = cells[5] as? Boolean ?: return null,
            )
        }
        // Tempo and pitch came later; an edit saved without them plays as it is.
        val speed = SoundSpeed.sanitize(SoundSpeed(number(map["tempo"]) ?: 1f, number(map["semitones"]) ?: 0f))
        // So did smoothing at cuts and the equalizer; without them an edit is exact and flat.
        val smooth = map["smooth"] == true
        val tone = AudioEditor.setTone(AudioEdit(rate, channels, frames, segments), EffectSettings.decode(map["tone"] as? String ?: "")).tone
        // Joined files, later still. Their lengths must add up to the source the pieces count in.
        val parts = (map["parts"] as? List<*> ?: emptyList<Any?>()).map { row ->
            val part = row as? Map<*, *> ?: return null
            AudioPart(
                uri = part["uri"] as? String ?: return null,
                name = part["name"] as? String ?: "",
                sampleRate = part.long("rate")?.toInt()?.takeIf { it in 1..768_000 } ?: return null,
                channels = part.long("channels")?.toInt()?.takeIf { it in 1..2 } ?: return null,
                frames = part.long("frames")?.takeIf { it > 0 } ?: return null,
            )
        }
        if (parts.size > AudioSources.MAX_PARTS || (parts.isNotEmpty() && AudioSources.frames(parts, rate) != frames)) return null
        // A second sound under the whole, the latest addition. One that cannot be read is damage, not "none".
        val under = (map["under"] as? Map<*, *>)?.let { row ->
            val track = UnderTrack(
                part = AudioPart(
                    uri = row["uri"] as? String ?: return null,
                    name = row["name"] as? String ?: "",
                    sampleRate = row.long("rate")?.toInt()?.takeIf { it in 1..768_000 } ?: return null,
                    channels = row.long("channels")?.toInt()?.takeIf { it in 1..2 } ?: return null,
                    frames = row.long("frames")?.takeIf { it > 0 } ?: return null,
                ),
                startFrame = row.long("start") ?: 0,
                level = number(row["level"]) ?: 0.5f,
                repeats = row["repeats"] == true,
                fades = row["fades"] != false,
            )
            UnderTracks.sanitize(track) ?: return null
        }
        // Markers, later again. One that cannot be read is left out, one out of place is brought inside the sound.
        val length = segments.sumOf { it.frames }
        val markers = Markers.tidy(
            (map["markers"] as? List<*>).orEmpty().mapNotNull { row ->
                val marker = row as? Map<*, *> ?: return@mapNotNull null
                AudioMarker(marker.long("at") ?: return@mapNotNull null, Markers.tidyLabel(marker["name"] as? String ?: ""))
            },
            length,
        )
        return AudioEdit(rate, channels, frames, segments, speed, smooth, tone, parts, under, markers)
    }

    /** A clip's texts; one without an id or without words is left out, and the rest is repaired with the clip. */
    private fun texts(raw: Any?): List<ClipText> = (raw as? List<*>).orEmpty().mapNotNull { row ->
        val map = row as? Map<*, *> ?: return@mapNotNull null
        val id = map.string("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val words = map.string("words")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        ClipText(
            id = id,
            words = words,
            fromMs = map.long("from") ?: 0,
            toMs = map.long("to") ?: Long.MAX_VALUE,
            x = number(map["x"]) ?: 0.5f,
            y = number(map["y"]) ?: ClipText.DEFAULT_Y,
            size = number(map["size"]) ?: ClipText.DEFAULT_SIZE,
            colour = map.long("colour")?.toInt() ?: ClipText.WHITE,
        )
    }

    /** A transition is its kind and its length; a kind this build does not know is a cut. */
    private fun transition(raw: Any?): Transition {
        val cells = raw as? List<*> ?: return Transition.CUT
        val kind = enumOr(cells.getOrNull(0) as? String, TransitionKind.CUT)
        val length = when (val value = cells.getOrNull(1)) {
            is Long -> value
            is Double -> value.toLong()
            else -> 0L
        }
        return Transition(kind, length)
    }

    /** A crop is four numbers; anything else is no crop. */
    private fun crop(raw: Any?): CropRect {
        val cells = (raw as? List<*>)?.map { number(it) ?: return CropRect.FULL } ?: return CropRect.FULL
        return if (cells.size == 4) CropRect(cells[0], cells[1], cells[2], cells[3]) else CropRect.FULL
    }

    private fun number(value: Any?): Float? = when (value) {
        is Double -> value.toFloat()
        is Long -> value.toFloat()
        else -> null
    }

    private fun Map<*, *>.string(key: String): String? = this[key] as? String

    private fun Map<*, *>.long(key: String): Long? = when (val value = this[key]) {
        is Long -> value
        is Double -> value.toLong()
        else -> null
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
