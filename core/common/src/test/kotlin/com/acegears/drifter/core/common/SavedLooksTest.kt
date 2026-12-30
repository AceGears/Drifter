package com.acegears.drifter.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedLooksTest {
    private val plain = Look(themeKey = "signature", accentColor = -1, cornerRadiusDp = -1, themeAmbience = true, textSize = 1f, backgroundPicture = "")
    private val evening = Look("ember", 0xFF8A3D, 18, false, 1.15f, "content://pictures/7")
    private val morning = Look("pure_light", -1, 2, true, 0.85f, "content://pictures/9")

    private fun saved(vararg names: String) = names.map { SavedLook(it, plain) }

    @Test
    fun aNameIsTidiedAndKeptToItsLength() {
        assertEquals("Evening", SavedLooks.cleanName("  Evening \n"))
        assertEquals("Late evening", SavedLooks.cleanName("Late \t  evening"))
        assertEquals("", SavedLooks.cleanName(" \u0000\u001F "))
        assertEquals(SavedLooks.MAX_NAME, SavedLooks.cleanName("x".repeat(200)).length)
    }

    @Test
    fun aNameThatCannotBeUsedIsToldWhy() {
        assertEquals("A look needs a name.", SavedLooks.nameProblem("   ", saved("Evening"), own = -1))
        assertEquals("There is already a look called Evening.", SavedLooks.nameProblem(" evening ", saved("Evening"), own = -1))
        assertNull(SavedLooks.nameProblem("Morning", saved("Evening"), own = -1))
        // A look may keep its own name, or change only its letters' case.
        assertNull(SavedLooks.nameProblem("EVENING", saved("Morning", "Evening"), own = 1))
        assertNotNull(SavedLooks.nameProblem("Morning", saved("Morning", "Evening"), own = 1))
    }

    @Test
    fun aNameThatIsOfferedIsAlwaysFree() {
        assertEquals("Ember", SavedLooks.freeName("Ember", saved("Evening")))
        assertEquals("Ember 2", SavedLooks.freeName("Ember", saved("ember")))
        assertEquals("Ember 3", SavedLooks.freeName("Ember", saved("Ember", "Ember 2")))
        assertEquals("Look", SavedLooks.freeName("  ", emptyList()))
        val long = "x".repeat(SavedLooks.MAX_NAME)
        val offered = SavedLooks.freeName(long, saved(long))
        assertTrue(offered.length <= SavedLooks.MAX_NAME && offered.endsWith(" 2") && SavedLooks.nameProblem(offered, saved(long), -1) == null)
    }

    @Test
    fun looksAreAddedRenamedAndRemoved() {
        var looks = SavedLooks.add(emptyList(), " Evening ", evening)
        looks = SavedLooks.add(looks, "Morning", morning)
        assertEquals(listOf(SavedLook("Evening", evening), SavedLook("Morning", morning)), looks)
        // A name that cannot be used changes nothing.
        assertEquals(looks, SavedLooks.add(looks, "evening", plain))
        assertEquals(looks, SavedLooks.add(looks, "", plain))
        assertEquals(looks, SavedLooks.rename(looks, 0, "Morning"))
        assertEquals(looks, SavedLooks.rename(looks, 5, "Night"))
        assertEquals(listOf("Night", "Morning"), SavedLooks.rename(looks, 0, "Night").map { it.name })
        assertEquals(evening, SavedLooks.rename(looks, 0, "Night")[0].look)
        assertEquals(listOf(SavedLook("Morning", morning)), SavedLooks.remove(looks, 0))
        assertEquals(looks, SavedLooks.remove(looks, -1))
        assertEquals(looks, SavedLooks.remove(looks, 2))
    }

    @Test
    fun noMoreThanTwelveAreKept() {
        assertEquals(12, SavedLooks.MAX_LOOKS)
        var looks = emptyList<SavedLook>()
        repeat(15) { looks = SavedLooks.add(looks, "Look ${it + 1}", plain) }
        assertEquals(12, looks.size)
        assertEquals("Look 12", looks.last().name)
        assertFalse(SavedLooks.canAdd(looks))
        assertTrue(SavedLooks.canAdd(looks.drop(1)))
    }

    @Test
    fun theLookInUseIsFound() {
        val looks = listOf(SavedLook("Evening", evening), SavedLook("Morning", morning), SavedLook("Morning again", morning))
        assertEquals(1, SavedLooks.inUse(looks, morning))
        assertEquals(0, SavedLooks.inUse(looks, evening))
        assertEquals(-1, SavedLooks.inUse(looks, plain))
        // Every part counts.
        assertEquals(-1, SavedLooks.inUse(looks, evening.copy(themeAmbience = true)))
        assertEquals(-1, SavedLooks.inUse(looks, evening.copy(backgroundPicture = "")))
        // A text size is one of the sizes on offer, however it was written down.
        assertEquals(0, SavedLooks.inUse(looks, evening.copy(textSize = 1.1500001f)))
    }

    @Test
    fun aPicturesAccessIsGivenBackOnlyWhenNothingRefersToItAnyMore() {
        val looks = listOf(SavedLook("Evening", evening), SavedLook("Morning", morning))
        // Still the background now.
        assertFalse(SavedLooks.mayGiveBack("content://pictures/3", emptyList(), nowShown = "content://pictures/3"))
        // Still in a saved look.
        assertFalse(SavedLooks.mayGiveBack("content://pictures/7", looks, nowShown = ""))
        assertFalse(SavedLooks.mayGiveBack("content://pictures/9", looks, nowShown = "content://pictures/7"))
        // In nothing any more.
        assertTrue(SavedLooks.mayGiveBack("content://pictures/3", looks, nowShown = "content://pictures/7"))
        assertTrue(SavedLooks.mayGiveBack("content://pictures/7", SavedLooks.remove(looks, 0), nowShown = ""))
        // No picture is nothing to give back.
        assertFalse(SavedLooks.mayGiveBack("", looks, nowShown = ""))
    }

    @Test
    fun aListComesBackFromItsTextAsItWas() {
        val looks = listOf(SavedLook("Evening \"late\" \\ 夜", evening), SavedLook("Morning", morning), SavedLook("Plain", plain))
        assertEquals(looks, SavedLooks.decode(SavedLooks.encode(looks)))
        assertEquals(emptyList<SavedLook>(), SavedLooks.decode(SavedLooks.encode(emptyList())))
        assertEquals(emptyList<SavedLook>(), SavedLooks.decode(""))
    }

    @Test
    fun damagedTextGivesWhatCanBeReadAndNeverFails() {
        assertEquals(emptyList<SavedLook>(), SavedLooks.decode("not json at all"))
        assertEquals(emptyList<SavedLook>(), SavedLooks.decode("{\"looks\": 7}"))
        assertEquals(emptyList<SavedLook>(), SavedLooks.decode("[1, 2, 3]"))
        assertEquals(emptyList<SavedLook>(), SavedLooks.decode("{\"looks\": [{\"name\": \"Half"))
        // A written-out list with one whole look, one without a name, one without a theme, one that is no look at all,
        // an unknown field, and figures out of range.
        val text = """{"format": 1, "later": true, "looks": [
            {"name": "Evening", "theme": "ember", "accent": 16747069, "corners": 18, "ambience": false, "textSize": 1.15, "picture": "content://pictures/7", "glow": 3},
            {"theme": "ember"},
            {"name": "No theme"},
            "words",
            {"name": "  Odd  ", "theme": "aurora", "accent": 99999999, "corners": 900, "textSize": 40, "picture": 5}
        ]}"""
        val read = SavedLooks.decode(text)
        assertEquals(2, read.size)
        assertEquals(SavedLook("Evening", evening), read[0])
        // What is missing or senseless falls back: no accent, the theme's own corners, ambience on, the largest size on offer, no picture.
        assertEquals(SavedLook("Odd", Look("aurora", -1, -1, true, 1.3f, "")), read[1])
    }

    @Test
    fun textWithTooManyOrTwiceNamedLooksIsRepairedOnReading() {
        val twice = SavedLooks.decode(SavedLooks.encode(listOf(SavedLook("Evening", evening), SavedLook("evening", morning))))
        assertEquals(listOf("Evening", "evening 2"), twice.map { it.name })
        val many = SavedLooks.decode(SavedLooks.encode(List(30) { SavedLook("Look ${it + 1}", plain) }))
        assertEquals(12, many.size)
        assertEquals("Look 12", many.last().name)
    }
}
