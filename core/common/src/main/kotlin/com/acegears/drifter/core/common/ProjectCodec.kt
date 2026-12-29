package com.acegears.drifter.core.common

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
    const val FORMAT = 1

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
                "audio" to project.video.includeAudio,
            ),
            "audio" to linkedMapOf("bitrate" to project.audio.bitrateKbps.toLong()),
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
                ),
                audio = AudioExportSettings(bitrateKbps = (audio.long("bitrate")?.toInt() ?: 192).coerceIn(32, 512)),
            ),
        )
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
