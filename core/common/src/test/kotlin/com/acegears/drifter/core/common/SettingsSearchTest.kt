package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private fun finds(typed: String, text: String) = SettingsSearch.matches(SettingsSearch.terms(typed), text)

    @Test
    fun nothingTypedFindsEverything() {
        assertEquals(emptyList<String>(), SettingsSearch.terms(""))
        assertEquals(emptyList<String>(), SettingsSearch.terms("   \t "))
        assertTrue(finds("", "High contrast"))
        assertTrue(finds("  ", ""))
    }

    @Test
    fun capitalsAndAccentsMakeNoDifference() {
        assertTrue(finds("HIGH", "High contrast"))
        assertTrue(finds("contrast", "HIGH CONTRAST"))
        assertTrue(finds("cafe", "Café lights"))
        assertTrue(finds("café", "Cafe lights"))
        assertTrue(finds("ÉMBER", "ember"))
    }

    @Test
    fun everyWordTypedMustBeFoundInAnyOrderAndAPartOfAWordIsEnough() {
        assertTrue(finds("high contrast", "High contrast: white or black text"))
        assertTrue(finds("contr hi", "High contrast"))
        assertTrue(finds("size text", "Text size"))
        assertFalse(finds("high volume", "High contrast"))
        assertFalse(finds("contrast x", "High contrast"))
        assertTrue(finds("qual", "Equalizer and audio enhancement"))
    }

    @Test
    fun signsBetweenWordsAreSpaces() {
        assertTrue(finds("10 band", "10-band equalizer"))
        assertTrue(finds("10-band", "10-band equalizer"))
        assertTrue(finds("home screen", "Home-screen widget"))
        assertTrue(finds("drifter's", "Drifter’s own text size"))
        assertEquals(listOf("2", "1"), SettingsSearch.terms("2 × 1"))
        assertEquals(emptyList<String>(), SettingsSearch.terms("- × !"))
    }

    @Test
    fun aWordTypedTwiceCountsOnce() {
        assertEquals(listOf("text", "size"), SettingsSearch.terms("Text text  SIZE text"))
    }

    @Test
    fun whatIsTypedIsKeptToOneLineOfAtMostSixtyCharacters() {
        assertEquals("high contrast", SettingsSearch.tidy("high\ncontrast"))
        assertEquals("high ", SettingsSearch.tidy("high "))
        assertEquals(" a", SettingsSearch.tidy(" a"))
        assertEquals(SettingsSearch.MAX_TYPED, SettingsSearch.tidy("x".repeat(200)).length)
        assertEquals("ab", SettingsSearch.tidy("a\u0000b\u001F"))
    }

    @Test
    fun whenNothingIsFoundTheWordsSayWhatWasLookedFor() {
        assertEquals("No setting has “hgih contrast” in its name or description.", SettingsSearch.nothingFound("  hgih   contrast "))
    }

    private fun filter(typed: String) = SettingsFilter<String>(typed).apply {
        section("[Appearance]", "Appearance")
        row("themes", "Theme Drifter Signature Midnight Obsidian")
        row("contrast", "High contrast white or black text")
        together("Text size") {
            row("size-title", "Drifter's own, on top of the phone's font size")
            row("size-small", "Small")
            row("size-large", "Large")
        }
        section("[Performance]", "Performance")
        together {
            row("mode-auto", "Automatic")
            row("mode-saver", "Battery saver")
            row("mode-note", "The modes govern decoration only")
        }
        section("[About]", "About")
        row("about", "Works offline. No account, no ads")
    }

    @Test
    fun withNothingTypedEveryRowIsThereUnderItsHeading() {
        val all = filter("")
        assertEquals(
            listOf(
                "[Appearance]", "themes", "contrast", "size-title", "size-small", "size-large",
                "[Performance]", "mode-auto", "mode-saver", "mode-note", "[About]", "about",
            ),
            all.rows,
        )
        assertEquals(5, all.found)
    }

    @Test
    fun aSettingFoundIsShownUnderItsHeadingAndHeadingsWithNothingFoundAreLeftOut() {
        val found = filter("contrast")
        assertEquals(listOf("[Appearance]", "contrast"), found.rows)
        assertEquals(1, found.found)
    }

    @Test
    fun rowsThatBelongTogetherAreFoundAndShownTogether() {
        assertEquals(listOf("[Performance]", "mode-auto", "mode-saver", "mode-note"), filter("battery").rows)
        // The words may be spread over the rows of one setting and the words given for all of it.
        assertEquals(listOf("[Appearance]", "size-title", "size-small", "size-large"), filter("text large").rows)
        assertEquals(1, filter("text large").found)
    }

    @Test
    fun aHeadingsOwnWordFindsEverythingUnderIt() {
        assertEquals(listOf("[About]", "about"), filter("about").rows)
        assertEquals(
            listOf("[Appearance]", "themes", "contrast", "size-title", "size-small", "size-large"),
            filter("appearance").rows,
        )
        // A word of the heading and a word of one setting: that setting only.
        assertEquals(listOf("[Appearance]", "contrast"), filter("appearance contrast").rows)
    }

    @Test
    fun wordsOfTwoDifferentSettingsFindNeither() {
        val none = filter("contrast battery")
        assertEquals(emptyList<String>(), none.rows)
        assertEquals(0, none.found)
    }

    @Test
    fun rowsBeforeAnyHeadingAreSettingsWithoutOne() {
        val list = SettingsFilter<String>("b").apply {
            row("a", "alpha")
            row("b", "beta")
        }
        assertEquals(listOf("b"), list.rows)
    }
}
