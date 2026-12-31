package com.acegears.drifter.core.common

/** What the small picture beside a saved project is taken from. */
sealed class ProjectPicture {
    /** The picture of the video at [uri] at [atMs]. */
    data class Still(val uri: String, val atMs: Long) : ProjectPicture()

    /** A song's cover, by its picture address ([TrackArtwork]). */
    data class Cover(val address: String) : ProjectPicture()

    /** Nothing to take one from: the project's plain sign stands in. */
    data object None : ProjectPicture()
}

/**
 * Which picture stands for a project in a list. It is worked out from the project each
 * time and read from the project's source files: nothing is kept in the project or beside
 * it, and a source that has gone simply gives no picture.
 */
object ProjectPictures {
    /** How far into the used part of a video's first clip its picture is taken: past a dark first frame. */
    private const val INTO_CLIP_MS = 500L
    private val SONG = Regex("content://media/[^/]+/audio/media/(\\d+)")

    fun of(project: Project): ProjectPicture {
        if (project.audioEdit != null || project.kind == ProjectKind.AUDIO) {
            val first = AudioSources.of(project).firstOrNull()?.uri ?: project.clips.firstOrNull()?.sourceUri
            // Only a song of the phone's library has a picture address; a picked file or a recording has none.
            val song = first?.let { SONG.matchEntire(it) }?.groupValues?.get(1)?.toLongOrNull() ?: return ProjectPicture.None
            return ProjectPicture.Cover(TrackArtwork.ofTrack(albumId = 0, trackId = song))
        }
        val clip = project.clips.firstOrNull() ?: return ProjectPicture.None
        val used = (clip.endMs - clip.startMs).coerceAtLeast(0)
        return ProjectPicture.Still(clip.sourceUri, clip.startMs + minOf(INTO_CLIP_MS, used / 2))
    }
}
