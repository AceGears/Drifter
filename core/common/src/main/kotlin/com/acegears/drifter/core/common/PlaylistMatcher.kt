package com.acegears.drifter.core.common

import com.acegears.drifter.core.model.Track

data class PlaylistMatch(val trackIds: List<Long>, val missing: List<String>)

/** Maps the lines of an imported playlist onto tracks that exist in the library. */
object PlaylistMatcher {

    /**
     * Each entry is matched by full path first (case-insensitively, relative paths resolved
     * against [baseDir] when it is known). If that fails, the bare file name is used, but only
     * when exactly one library track has that name. Entries that cannot be matched are
     * returned in [PlaylistMatch.missing] so the user can be told.
     */
    fun match(entries: List<M3uEntry>, baseDir: String?, tracks: List<Track>): PlaylistMatch {
        val byPath = HashMap<String, Long>(tracks.size)
        val byName = HashMap<String, MutableList<Long>>(tracks.size)
        for (track in tracks) {
            byPath[(track.folderPath.trimEnd('/') + "/" + track.fileName).lowercase()] = track.id
            byName.getOrPut(track.fileName.lowercase()) { ArrayList(1) } += track.id
        }
        val ids = ArrayList<Long>(entries.size)
        val missing = ArrayList<String>()
        for (entry in entries) {
            val location = entry.location.trim()
            val isFileUrl = location.startsWith("file://", ignoreCase = true)
            if (location.contains("://") && !isFileUrl) {
                missing += entry.location
                continue
            }
            val path = when {
                isFileUrl || location.startsWith("/") -> M3u.resolve("/", location)
                baseDir != null -> M3u.resolve(baseDir, location)
                else -> null
            }
            val byFullPath = path?.let { byPath[it.lowercase()] }
            if (byFullPath != null) {
                ids += byFullPath
                continue
            }
            val name = location.replace('\\', '/').substringAfterLast('/').lowercase()
            val sameName = byName[name]
            if (sameName != null && sameName.size == 1) ids += sameName[0] else missing += entry.location
        }
        return PlaylistMatch(ids, missing)
    }
}
