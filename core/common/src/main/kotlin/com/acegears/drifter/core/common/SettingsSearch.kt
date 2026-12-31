package com.acegears.drifter.core.common

import java.text.Normalizer
import java.util.Locale

/**
 * Looking for a setting by words: what is typed is cut into words, and a setting is found
 * when every one of them is in its name, its description or its heading, as a word or a
 * part of one. Capitals, accents and the signs between words make no difference.
 */
object SettingsSearch {
    /** As much as the field takes. */
    const val MAX_TYPED = 60

    /** What the field holds after a keystroke: one line, no control characters, not too long. */
    fun tidy(typed: String): String {
        val line = StringBuilder()
        for (c in typed) {
            when {
                c == '\n' || c == '\r' || c == '\t' -> line.append(' ')
                c.isISOControl() -> Unit
                else -> line.append(c)
            }
        }
        return if (line.length > MAX_TYPED) line.substring(0, MAX_TYPED) else line.toString()
    }

    /** [text] as it is compared: small letters without accents, everything else a space. */
    fun fold(text: String): String {
        val apart = Normalizer.normalize(text, Normalizer.Form.NFD)
        val folded = StringBuilder(apart.length)
        for (c in apart) {
            when {
                Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> Unit
                c.isLetterOrDigit() -> folded.append(c)
                else -> folded.append(' ')
            }
        }
        return folded.toString().lowercase(Locale.ROOT)
    }

    /** The words of what was typed, each once, in the order typed. None means "everything". */
    fun terms(typed: String): List<String> = fold(typed).split(' ').filter { it.isNotEmpty() }.distinct()

    /** Whether every one of [terms] is in [text]. */
    fun matches(terms: List<String>, text: String): Boolean {
        if (terms.isEmpty()) return true
        val folded = fold(text)
        return terms.all { folded.contains(it) }
    }

    /** What the screen says in the list's place when nothing was found. */
    fun nothingFound(typed: String): String {
        val asked = typed.trim().split(Regex("\\s+")).joinToString(" ")
        return "No setting has “$asked” in its name or description."
    }
}

/**
 * The rows of a settings screen that a search leaves, in their order. Rows are handed in as
 * the screen is put together: a heading opens a section, a row is a setting by itself, and
 * rows given [together] are one setting, found and shown as one. A heading is kept only when
 * a setting under it is, and a word of the heading counts for every setting under it.
 */
class SettingsFilter<R>(typed: String) {
    private val terms = SettingsSearch.terms(typed)
    private val kept = ArrayList<R>()
    private var heading: R? = null
    private var headingWords = ""
    private var headingDue = false
    private var group: ArrayList<R>? = null
    private val groupWords = StringBuilder()

    /** The rows to show, headings among them. */
    val rows: List<R> get() = kept

    /** How many settings were found. */
    var found: Int = 0
        private set

    fun section(header: R, title: String) {
        heading = header
        headingWords = title
        headingDue = true
    }

    /** One row; [find] is what it can be found by. Inside [together] it joins that setting. */
    fun row(row: R, find: String) {
        val open = group
        if (open != null) {
            open.add(row)
            groupWords.append(' ').append(find)
        } else {
            keep(listOf(row), find)
        }
    }

    /** The rows handed in by [rows] are one setting, found by any of their words and by [find]. */
    fun together(find: String = "", rows: SettingsFilter<R>.() -> Unit) {
        check(group == null) { "a setting cannot hold another" }
        val open = ArrayList<R>()
        group = open
        groupWords.setLength(0)
        groupWords.append(find)
        try {
            rows()
        } finally {
            group = null
        }
        if (open.isNotEmpty()) keep(open, groupWords.toString())
    }

    private fun keep(setting: List<R>, find: String) {
        if (!SettingsSearch.matches(terms, "$headingWords $find")) return
        val header = heading
        if (headingDue && header != null) {
            kept.add(header)
            headingDue = false
        }
        kept.addAll(setting)
        found++
    }
}
