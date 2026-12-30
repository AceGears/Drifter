package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.Track

/**
 * What the user changed about how one track is shown. A null field is "as the file says".
 * It is kept in Drifter beside the library, never written into the file.
 */
data class TrackEdit(
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
) {
    val isEmpty: Boolean
        get() = title == null && artist == null && albumArtist == null && genre == null && year == null && trackNumber == null
}

/** The fields of the edit screen, as typed. */
data class TrackForm(
    val title: String,
    val artist: String,
    val albumArtist: String,
    val genre: String,
    val year: String,
    val trackNumber: String,
)

/** The rules of editing a track's details: what is shown, what counts as a change, what is refused. */
object TrackEdits {
    const val MAX_TEXT = 200
    private const val MAX_YEAR = 9999
    private const val MAX_TRACK = 999

    /**
     * The track as it is shown: [track] with the fields [edit] has laid over it, and with
     * [albumTitle], the name the user gave its whole album, when there is one. The album
     * stays the same album (its id is not touched): only its name is shown differently.
     */
    fun apply(track: Track, edit: TrackEdit?, albumTitle: String? = null): Track {
        val edited = edit != null && !edit.isEmpty
        if (!edited && albumTitle == null) return track
        return track.copy(
            title = edit?.title ?: track.title,
            artist = edit?.artist ?: track.artist,
            album = albumTitle ?: track.album,
            albumArtist = edit?.albumArtist ?: track.albumArtist,
            genre = edit?.genre ?: track.genre,
            year = edit?.year ?: track.year,
            trackNumber = edit?.trackNumber ?: track.trackNumber,
        )
    }

    /** The name to keep for an album whose files call it [fileTitle], given what was [typed]; null when that is no change. */
    fun albumTitle(fileTitle: String, typed: String): String? = text(typed).takeIf { it.isNotEmpty() && it != fileTitle }

    /** What the edit screen starts with: the track as it is shown; a number that is not known is an empty field. */
    fun form(shown: Track): TrackForm = TrackForm(
        title = shown.title,
        artist = shown.artist,
        albumArtist = shown.albumArtist,
        genre = shown.genre,
        year = if (shown.year > 0) shown.year.toString() else "",
        trackNumber = if (shown.trackNumber > 0) shown.trackNumber.toString() else "",
    )

    /** Why [form] cannot be saved, in words for the screen; null when it can. */
    fun problem(form: TrackForm): String? = when {
        form.year.isNotBlank() && number(form.year, MAX_YEAR) == null -> "The year must be a number from 1 to $MAX_YEAR."
        form.trackNumber.isNotBlank() && number(form.trackNumber, MAX_TRACK) == null -> "The track number must be from 1 to $MAX_TRACK."
        else -> null
    }

    /**
     * The edit [form] amounts to for the track whose file says [file]: only the fields that
     * differ from the file. An empty field means "as in the file", and so does typing what
     * the file says.
     */
    fun fromForm(file: Track, form: TrackForm): TrackEdit = TrackEdit(
        title = text(form.title).takeIf { it.isNotEmpty() && it != file.title },
        artist = text(form.artist).takeIf { it.isNotEmpty() && it != file.artist },
        albumArtist = text(form.albumArtist).takeIf { it.isNotEmpty() && it != file.albumArtist },
        genre = text(form.genre).takeIf { it.isNotEmpty() && it != file.genre },
        year = number(form.year, MAX_YEAR)?.takeIf { it != file.year },
        trackNumber = number(form.trackNumber, MAX_TRACK)?.takeIf { it != file.trackNumber },
    )

    /** "Edited in Drifter: title and artist." Empty when nothing was. */
    fun inWords(edit: TrackEdit?): String {
        if (edit == null || edit.isEmpty) return ""
        val names = listOfNotNull(
            "title".takeIf { edit.title != null },
            "artist".takeIf { edit.artist != null },
            "album artist".takeIf { edit.albumArtist != null },
            "genre".takeIf { edit.genre != null },
            "year".takeIf { edit.year != null },
            "track number".takeIf { edit.trackNumber != null },
        )
        val list = if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + " and " + names.last()
        return "Edited in Drifter: $list."
    }

    private fun text(typed: String): String = typed.trim().replace(Regex("\\s+"), " ").take(MAX_TEXT).trim()

    private fun number(typed: String, max: Int): Int? {
        val body = typed.trim()
        if (body.isEmpty() || body.length > 6 || !body.all { it in '0'..'9' }) return null
        val value = body.toInt()
        return if (value in 1..max) value else null
    }
}
