package com.acegears.drifter.feature.musicplayer

import com.acegears.drifter.core.model.CollectionKind
import com.acegears.drifter.core.model.CollectionRef

/** Screens inside the Music Player mode, encoded as strings so the back stack can be saved. */
internal object MusicRoute {
    const val HOME = "home"
    const val SEARCH = "search"

    private const val COLLECTION = "collection"

    // A control character that cannot appear in names, so keys never need escaping.
    private const val SEPARATOR = '\u001F'

    fun collection(ref: CollectionRef): String =
        listOf(COLLECTION, ref.kind.name, ref.key, ref.title).joinToString(SEPARATOR.toString())

    /** The collection a route points at, or null if it is not a collection route. */
    fun parseCollection(route: String): CollectionRef? {
        val parts = route.split(SEPARATOR, limit = 4)
        if (parts.size != 4 || parts[0] != COLLECTION) return null
        val kind = CollectionKind.entries.firstOrNull { it.name == parts[1] } ?: return null
        return CollectionRef(kind, parts[2], parts[3])
    }
}

internal fun unknownIfEmpty(text: String, what: String): String = text.ifEmpty { "Unknown $what" }
