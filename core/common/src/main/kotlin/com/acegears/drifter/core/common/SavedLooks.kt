package com.acegears.drifter.core.common

/**
 * What makes up how Drifter looks: the theme, the accent colour chosen instead of the theme's
 * (-1 for none), the corners' roundness (-1 for the theme's own), whether the theme's ambience
 * is on, Drifter's text size and the address of the background picture (empty for none).
 */
data class Look(
    val themeKey: String,
    val accentColor: Int,
    val cornerRadiusDp: Int,
    val themeAmbience: Boolean,
    val textSize: Float,
    val backgroundPicture: String,
)

/** A look kept under a name, to go back to. */
data class SavedLook(val name: String, val look: Look)

/**
 * The rules for the list of saved looks: names, how many, which one is in use, what the list
 * looks like as text, and when the access to a background picture may be given back.
 */
object SavedLooks {
    const val MAX_LOOKS = 12
    const val MAX_NAME = 40
    private const val FORMAT = 1
    private const val MAX_CORNERS = 64

    /** A name as it is kept: without line breaks and the like, single spaces, no longer than [MAX_NAME]. */
    fun cleanName(typed: String): String =
        typed.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().split(Regex("\\s+")).joinToString(" ").take(MAX_NAME).trim()

    /** Why [typed] cannot be the name of a look, or null when it can. [own] is the place of the look being renamed, -1 for a new one. */
    fun nameProblem(typed: String, looks: List<SavedLook>, own: Int): String? {
        val name = cleanName(typed)
        if (name.isEmpty()) return "A look needs a name."
        val other = looks.withIndex().firstOrNull { (index, look) -> index != own && look.name.equals(name, ignoreCase = true) }
        return other?.let { "There is already a look called ${it.value.name}." }
    }

    /** [wanted], or [wanted] with the first number after it that makes it a name no saved look has. */
    fun freeName(wanted: String, looks: List<SavedLook>): String {
        val base = cleanName(wanted).ifEmpty { "Look" }
        if (nameProblem(base, looks, own = -1) == null) return base
        var number = 2
        while (true) {
            val ending = " $number"
            val candidate = base.take(MAX_NAME - ending.length).trimEnd() + ending
            if (nameProblem(candidate, looks, own = -1) == null) return candidate
            number++
        }
    }

    fun canAdd(looks: List<SavedLook>): Boolean = looks.size < MAX_LOOKS

    /** [looks] with [look] added last under [name]; unchanged when the list is full or the name cannot be used. */
    fun add(looks: List<SavedLook>, name: String, look: Look): List<SavedLook> =
        if (!canAdd(looks) || nameProblem(name, looks, own = -1) != null) looks else looks + SavedLook(cleanName(name), tidy(look))

    fun rename(looks: List<SavedLook>, index: Int, name: String): List<SavedLook> =
        if (index !in looks.indices || nameProblem(name, looks, own = index) != null) looks
        else looks.mapIndexed { at, saved -> if (at == index) saved.copy(name = cleanName(name)) else saved }

    fun remove(looks: List<SavedLook>, index: Int): List<SavedLook> =
        if (index !in looks.indices) looks else looks.filterIndexed { at, _ -> at != index }

    /** The place of the first saved look that is exactly how Drifter looks [now]; -1 when none is. */
    fun inUse(looks: List<SavedLook>, now: Look): Int {
        val current = tidy(now)
        return looks.indexOfFirst { tidy(it.look) == current }
    }

    /**
     * Whether Drifter may give back its access to the picture at [uri]: only when neither the
     * background [nowShown] nor any saved look refers to it any more. A look refers to its
     * picture by address only, so the access is what keeps the look whole.
     */
    fun mayGiveBack(uri: String, looks: List<SavedLook>, nowShown: String): Boolean =
        uri.isNotEmpty() && uri != nowShown && looks.none { it.look.backgroundPicture == uri }

    fun encode(looks: List<SavedLook>): String = MiniJson.write(
        mapOf(
            "format" to FORMAT,
            "looks" to looks.map { (name, look) ->
                mapOf(
                    "name" to name,
                    "theme" to look.themeKey,
                    "accent" to look.accentColor,
                    "corners" to look.cornerRadiusDp,
                    "ambience" to look.themeAmbience,
                    "textSize" to look.textSize,
                    "picture" to look.backgroundPicture,
                )
            },
        ),
    )

    /**
     * The list [text] holds. Whatever cannot be read is left out or falls back, and nothing
     * here fails: an entry without a name or a theme is dropped, a figure out of range is
     * taken as "none", names are made to differ, and no more than [MAX_LOOKS] are kept.
     */
    fun decode(text: String): List<SavedLook> {
        if (text.isBlank()) return emptyList()
        val root = try {
            MiniJson.parse(text)
        } catch (_: MiniJsonException) {
            return emptyList()
        }
        val entries = (root as? Map<*, *>)?.get("looks") as? List<*> ?: return emptyList()
        var looks = emptyList<SavedLook>()
        for (entry in entries) {
            if (!canAdd(looks)) break
            val fields = entry as? Map<*, *> ?: continue
            val name = cleanName(fields["name"] as? String ?: continue)
            val theme = (fields["theme"] as? String)?.trim().orEmpty()
            if (name.isEmpty() || theme.isEmpty()) continue
            val look = Look(
                themeKey = theme,
                accentColor = (fields["accent"] as? Number)?.toLong()?.takeIf { it in 0..0xFFFFFF }?.toInt() ?: -1,
                cornerRadiusDp = (fields["corners"] as? Number)?.toLong()?.takeIf { it in 0..MAX_CORNERS }?.toInt() ?: -1,
                themeAmbience = fields["ambience"] as? Boolean ?: true,
                textSize = TextSize.nearest((fields["textSize"] as? Number)?.toFloat() ?: TextSize.DEFAULT),
                backgroundPicture = fields["picture"] as? String ?: "",
            )
            looks = looks + SavedLook(freeName(name, looks), look)
        }
        return looks
    }

    /** [look] with every part as it is kept: figures out of range taken as "none", the text size one of those on offer. */
    private fun tidy(look: Look): Look = look.copy(
        themeKey = look.themeKey.trim(),
        accentColor = if (look.accentColor in 0..0xFFFFFF) look.accentColor else -1,
        cornerRadiusDp = if (look.cornerRadiusDp in 0..MAX_CORNERS) look.cornerRadiusDp else -1,
        textSize = TextSize.nearest(look.textSize),
    )
}
