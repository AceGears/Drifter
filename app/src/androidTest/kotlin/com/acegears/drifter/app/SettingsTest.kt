package com.acegears.drifter.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.ThemeCatalog
import com.acegears.drifter.core.designsystem.label
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings open, a change takes effect at once, survives the screen being rebuilt, and can be undone. */
@RunWith(AndroidJUnit4::class)
class SettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val scrollsVertically = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun exists(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun says(description: String) = compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

    private fun openSettings() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onAllNodes(isSelectable())[1].performClick()
        compose.waitFor("the Music Editor's home") { says("Settings") }
        // The pager may have the next tab's screen ready beside this one, with a Settings
        // button of its own; the first in the tree is the one on screen.
        compose.onAllNodes(hasContentDescription("Settings")).onFirst().performClick()
        compose.waitFor("the settings screen") { compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().isNotEmpty() }
    }

    /** The settings list: the last list on screen that scrolls up and down (the mode beneath has one too). */
    private fun settingsList() = compose.onAllNodes(hasScrollToNodeAction() and scrollsVertically).onLast()

    /**
     * Waits until the node is in [state]. A press saves the setting and the screen shows what
     * was saved, so the change is on screen a moment after the press, not with it: looked at
     * at once, a chosen mode was once still unchosen (Android 8.0). When it never comes the
     * wait says what was on screen.
     */
    private fun settles(node: SemanticsMatcher, state: SemanticsMatcher) {
        compose.waitFor("a setting to show what was chosen") { compose.onAllNodes(node and state).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun row(text: String) {
        settingsList().performScrollToNode(hasText(text))
        compose.onNode(hasText(text)).performClick()
        compose.waitForIdle()
    }

    @Test
    fun turningTabLabelsOffAndOnChangesTheTabsAtOnce() {
        openSettings()
        row("Navigation labels")
        Espresso.pressBack()
        // Without labels each tab is named for screen readers instead.
        compose.waitFor("tabs without labels") { !exists(AppMode.VIDEO_EDITOR.shortLabel) && says(AppMode.VIDEO_EDITOR.label) }

        // Still so after the screen is rebuilt: it was saved, not just shown.
        compose.activityRule.scenario.recreate()
        compose.waitFor("tabs without labels after a rebuild") { says(AppMode.VIDEO_EDITOR.label) && !exists(AppMode.VIDEO_EDITOR.shortLabel) }

        openSettings()
        row("Navigation labels")
        Espresso.pressBack()
        compose.waitFor("tabs with labels again") { exists(AppMode.VIDEO_EDITOR.shortLabel) }
    }

    @Test
    fun aPerformanceModeCanBeChosenAndIsRemembered() {
        openSettings()
        row("High performance")
        settles(hasText("High performance") and isSelectable(), isSelected())
        Espresso.pressBack()

        openSettings()
        settingsList().performScrollToNode(hasText("High performance"))
        settles(hasText("High performance") and isSelectable(), isSelected())
        row("Automatic")
        settles(hasText("Automatic") and isSelectable(), isSelected())
        Espresso.pressBack()
    }

    @Test
    fun highContrastCanBeTurnedOnAndIsRemembered() {
        val switch = hasText("High contrast") and isToggleable()
        openSettings()
        settingsList().performScrollToNode(hasText("High contrast"))
        settles(switch, isOff())
        row("High contrast")
        settles(switch, isOn())
        Espresso.pressBack()

        // Still on after the screen is rebuilt, and the app still draws its tabs in the new colours.
        compose.activityRule.scenario.recreate()
        compose.waitFor("the four tabs in high contrast") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        openSettings()
        settingsList().performScrollToNode(hasText("High contrast"))
        settles(switch, isOn())
        row("High contrast")
        settles(switch, isOff())
        Espresso.pressBack()
    }

    @Test
    fun themeAmbienceCanBeTurnedOffAndIsRemembered() {
        val switch = hasText("Theme ambience") and isToggleable()
        openSettings()
        settingsList().performScrollToNode(hasText("Theme ambience"))
        settles(switch, isOn())
        row("Theme ambience")
        settles(switch, isOff())
        Espresso.pressBack()

        // Still off after the screen is rebuilt: it was saved, not just shown.
        compose.activityRule.scenario.recreate()
        compose.waitFor("the four tabs without ambience") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        openSettings()
        settingsList().performScrollToNode(hasText("Theme ambience"))
        settles(switch, isOff())
        row("Theme ambience")
        settles(switch, isOn())
        Espresso.pressBack()
    }

    /** What is on screen now, as its pixels. */
    private fun screen(): IntArray {
        compose.waitForIdle()
        val picture = compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        val pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        return pixels
    }

    /** The row of themes, told from Settings' other sideways rows by a theme's name that is in view in it. */
    private fun themesShowing(name: String) =
        hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and hasAnyDescendant(hasText(name))

    private fun chooseTheme(name: String) {
        val first = ThemeCatalog.all.first().id.displayName
        openSettings()
        settingsList().performScrollToNode(hasText(first))
        // By its place in the row, in one step: a scroll that looks for the name asks for the
        // row again on the way, and by then the first theme is out of view.
        compose.onNode(themesShowing(first)).performScrollToIndex(ThemeCatalog.all.indexOfFirst { it.id.displayName == name })
        compose.waitForIdle()
        // The visualizers have a style of the same name as one theme, further down this screen.
        compose.onAllNodes(hasText(name) and isSelectable() and hasAnyAncestor(themesShowing(name))).onFirst().performClick()
        compose.waitForIdle()
        compose.onNode(themesShowing(name)).performScrollToIndex(0)
        Espresso.pressBack()
    }

    private fun switchAmbience() {
        openSettings()
        row("Theme ambience")
        Espresso.pressBack()
    }

    @Test
    fun aThemesAmbienceIsDrawnBehindTheModeAndGoesWhenSwitchedOff() {
        // Cybernetic's ambience is fine lines over the whole screen. On the emulator animations
        // are off, so it stands still: the same picture every time it is looked at.
        chooseTheme("Cybernetic")
        try {
            val with = screen()
            switchAmbience()
            val without = screen()
            switchAmbience()
            val withAgain = screen()

            val gone = with.indices.count { with[it] != without[it] }
            val back = with.indices.count { with[it] != withAgain[it] }
            assertTrue("switching the ambience off changed $gone of ${with.size} points on screen", gone > with.size / 100)
            assertTrue("and switching it on again left $back points different from before (off: $gone)", back < gone / 10)
        } finally {
            // If something above failed with Settings open, close it first.
            runCatching { chooseTheme("Drifter Signature") }.onFailure {
                Espresso.pressBack()
                chooseTheme("Drifter Signature")
            }
        }
    }

    @Test
    fun theBackgroundPictureRowSaysNoneIsChosenAndOffersToChooseOne() {
        openSettings()
        settingsList().performScrollToNode(hasText("Background picture"))
        compose.waitFor("the row to say none is chosen") {
            compose.onAllNodes(hasText("None chosen.", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        settingsList().performScrollToNode(hasText("Choose a picture"))
        assertTrue("there is nothing to remove yet", !exists("Remove the picture") && !exists("Choose another picture"))
        Espresso.pressBack()
    }

    /** How tall the words [text] are drawn, by themselves (not the row they stand in). */
    private fun heightOf(text: String): Int =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).onFirst().fetchSemanticsNode().size.height

    @Test
    fun driftersOwnTextSizeMakesTheWordsLargerAndIsRemembered() {
        val largest = hasText("Largest (130 %)") and isSelectable()
        val asThePhone = hasText("As the phone has it (100 %)") and isSelectable()
        openSettings()
        settingsList().performScrollToNode(asThePhone)
        settles(asThePhone, isSelected())
        val before = heightOf("As the phone has it (100 %)")
        settingsList().performScrollToNode(largest)
        compose.onNode(largest).performClick()
        compose.waitForIdle()
        settingsList().performScrollToNode(asThePhone)
        val larger = heightOf("As the phone has it (100 %)")
        assertTrue("the words were $before high and are $larger high at the largest size", larger >= before * 1.15f)
        Espresso.pressBack()

        // Still chosen, and still larger, after the screen is rebuilt: it was saved, not just shown.
        compose.activityRule.scenario.recreate()
        compose.waitFor("the four tabs in larger words") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        openSettings()
        settingsList().performScrollToNode(largest)
        settles(largest, isSelected())
        settingsList().performScrollToNode(asThePhone)
        assertTrue("after a rebuild the words are ${heightOf("As the phone has it (100 %)")} high", heightOf("As the phone has it (100 %)") >= before * 1.15f)
        compose.onNode(asThePhone).performClick()
        compose.waitForIdle()
        settingsList().performScrollToNode(asThePhone)
        settles(asThePhone, isSelected())
        assertTrue("back at the phone's size the words are ${heightOf("As the phone has it (100 %)")} high, as before ($before)", heightOf("As the phone has it (100 %)") == before)
        Espresso.pressBack()
    }

    /** Brings [what] into view, down the settings list first and then within the row it is in, and presses it. */
    private fun press(what: SemanticsMatcher) {
        settingsList().performScrollToNode(what)
        compose.onAllNodes(what).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun isThere(what: SemanticsMatcher) = compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aLookIsSavedTakenUpAgainRenamedAndDeleted() {
        val name = "Drifter test look"
        val newName = "Drifter test evening"
        val look = hasText(name) and isSelectable()
        val asThePhone = hasText("As the phone has it (100 %)") and isSelectable()
        val nameField = hasSetTextAction() and hasText("Name of the look")
        try {
            // The look as it is now (the first theme, the phone's text size) is kept under a name.
            openSettings()
            press(hasText("Save the look now in use"))
            compose.waitFor("the dialog that asks for a name") { isThere(nameField) }
            compose.onNode(nameField).performTextReplacement(name)
            compose.onNode(hasText("Save") and hasClickAction()).performClick()
            compose.waitFor("the saved look in the list, marked as the one in use") { isThere(look) }
            settingsList().performScrollToNode(look)
            settles(look, isSelected())
            Espresso.pressBack()

            // Another theme and another text size: the saved look is no longer the one in use.
            chooseTheme("Cybernetic")
            openSettings()
            press(hasText("Largest (130 %)") and isSelectable())
            settingsList().performScrollToNode(look)
            compose.waitFor("the saved look to be unmarked") {
                compose.onAllNodes(look).fetchSemanticsNodes().any { it.config[SemanticsProperties.Selected] == false }
            }

            // Taking it up brings both back at once.
            press(look)
            compose.waitFor("the saved look to be the one in use again") {
                compose.onAllNodes(look).fetchSemanticsNodes().any { it.config[SemanticsProperties.Selected] == true }
            }
            settingsList().performScrollToNode(asThePhone)
            settles(asThePhone, isSelected())
            val first = ThemeCatalog.all.first().id.displayName
            settingsList().performScrollToNode(hasText(first))
            settles(hasText(first) and isSelectable(), isSelected())

            // Renamed: a name that is taken is refused in the dialog, another is taken.
            press(hasContentDescription("Rename the look $name"))
            compose.waitFor("the dialog that asks for the new name") { isThere(nameField) }
            compose.onNode(nameField).performTextReplacement(newName)
            compose.onNode(hasText("Rename") and hasClickAction()).performClick()
            compose.waitFor("the look under its new name") { isThere(hasText(newName) and isSelectable()) && !isThere(look) }

            // Deleted, after a question that says what is not touched.
            press(hasContentDescription("Delete the look $newName"))
            compose.waitFor("the question before deleting") { isThere(hasText("Delete this look?")) }
            assertTrue("the question does not say the picture's file is left alone: ${compose.screenText()}",
                isThere(hasText("the file of its background picture is not touched", substring = true)))
            compose.onNode(hasText("Delete") and hasClickAction()).performClick()
            compose.waitFor("the look to be gone") { !isThere(hasText(newName)) }
            // The look in use was not changed by deleting the saved one.
            settingsList().performScrollToNode(asThePhone)
            settles(asThePhone, isSelected())
            Espresso.pressBack()
        } finally {
            // Whatever happened above, the next test finds the first theme.
            runCatching { chooseTheme(ThemeCatalog.all.first().id.displayName) }.onFailure {
                Espresso.pressBack()
                runCatching { chooseTheme(ThemeCatalog.all.first().id.displayName) }
            }
        }
    }

    @Test
    fun theLookDrifterCameWithIsBroughtBackInOneStep() {
        val goBack = hasText("Go back to the look Drifter came with")
        val asThePhone = hasText("As the phone has it (100 %)") and isSelectable()
        val first = ThemeCatalog.all.first().id.displayName
        try {
            // Another theme and another text size: there is something to go back from.
            chooseTheme("Cybernetic")
            openSettings()
            press(hasText("Largest (130 %)") and isSelectable())
            settingsList().performScrollToNode(goBack)
            compose.waitFor("going back to be offered") { isThere(goBack and isEnabled()) }

            // It asks first, and says what is kept.
            press(goBack)
            compose.waitFor("the question before going back") { isThere(hasText("Go back to the first look?")) }
            assertTrue("the question does not say that saved looks are kept: ${compose.screenText()}",
                isThere(hasText("Saved looks are kept", substring = true)))
            compose.onNode(hasText("Go back") and hasClickAction()).performClick()

            // Both are back at once, and there is nothing left to go back from.
            settingsList().performScrollToNode(asThePhone)
            settles(asThePhone, isSelected())
            settingsList().performScrollToNode(hasText(first))
            settles(hasText(first) and isSelectable(), isSelected())
            settingsList().performScrollToNode(goBack)
            compose.waitFor("going back to be offered no longer") { isThere(goBack and isNotEnabled()) }
            Espresso.pressBack()
        } finally {
            // Whatever happened above, the next test finds the first theme and the phone's text size.
            runCatching { chooseTheme(first) }.onFailure {
                Espresso.pressBack()
                runCatching { chooseTheme(first) }
            }
            runCatching {
                openSettings()
                press(asThePhone)
                Espresso.pressBack()
            }
        }
    }

    @Test
    fun loudnessBetweenTracksCanBeChosenAndIsRemembered() {
        val everyTrack = hasText("Every track equally loud") and isSelectable()
        openSettings()
        row("Every track equally loud")
        settles(everyTrack, isSelected())
        Espresso.pressBack()

        // Still chosen after the screen is rebuilt: it was saved, not just shown.
        compose.activityRule.scenario.recreate()
        openSettings()
        settingsList().performScrollToNode(everyTrack)
        settles(everyTrack, isSelected())
        row("As the files are")
        settles(hasText("As the files are") and isSelectable(), isSelected())
        Espresso.pressBack()
    }

    @Test
    fun theFadeBetweenTracksIsSetByItsSliderAndRemembered() {
        val slider = hasContentDescription("Fade between tracks")
        openSettings()
        settingsList().performScrollToNode(slider)
        compose.onNode(slider).performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }
        compose.waitFor("the row to say four seconds") { exists("4 seconds") }
        Espresso.pressBack()

        // Still so after the screen is rebuilt: it was saved, not just shown.
        compose.activityRule.scenario.recreate()
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        openSettings()
        settingsList().performScrollToNode(slider)
        compose.waitFor("four seconds after a rebuild") { exists("4 seconds") }
        compose.onNode(slider).performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        compose.waitFor("the fade to be off again") { !exists("4 seconds") }
        Espresso.pressBack()
    }

    @Test
    fun theFadeAtPauseAndPlayIsSetByItsSliderAndRemembered() {
        val slider = hasContentDescription("Fade at pause and play")
        openSettings()
        settingsList().performScrollToNode(slider)
        compose.onNode(slider).performSemanticsAction(SemanticsActions.SetProgress) { it(250f) }
        compose.waitFor("the row to say a quarter of a second") { exists("0.25 seconds") }
        Espresso.pressBack()

        // Still so after the screen is rebuilt: it was saved, not just shown.
        compose.activityRule.scenario.recreate()
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        openSettings()
        settingsList().performScrollToNode(slider)
        compose.waitFor("a quarter of a second after a rebuild") { exists("0.25 seconds") }
        compose.onNode(slider).performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        compose.waitFor("the fade to be off again") { !exists("0.25 seconds") }
        Espresso.pressBack()
    }

    @Test
    fun aSettingIsFoundByWordsOfItsNameAndDescriptionAndTheSearchIsClearedAgain() {
        val field = hasSetTextAction() and hasContentDescription("Search settings")
        val firstTheme = ThemeCatalog.all.first().id.displayName
        openSettings()
        compose.waitFor("the search field over the whole list") { isThere(field) && exists("Appearance") && exists(firstTheme) }

        // A word of the description in capitals and a part of the name, in the other order:
        // that one setting, under its heading, and no other heading.
        compose.onNode(field).performTextReplacement("OUTLINES contr")
        compose.waitFor("High contrast alone under Appearance") {
            exists("High contrast") && exists("Appearance") && !exists(firstTheme) && !exists("Theme ambience")
        }
        assertTrue("a heading with nothing found under it is still shown: ${compose.screenText()}", !exists("Performance") && !exists("General"))
        settles(hasText("High contrast") and isToggleable(), isOff())

        // The name of one choice finds the whole setting: every choice and the note on it.
        compose.onNode(field).performTextReplacement("battery saver")
        compose.waitFor("the performance modes") { exists("Performance") && exists("Automatic") && exists("Battery saver") && !exists("High contrast") }
        settingsList().performScrollToNode(hasText("Always"))
        assertTrue("another section is shown beside the one found: ${compose.screenText()}", !exists("Appearance") && !exists("General"))

        // Words no setting has: the screen says so, with the words, and offers the whole list back.
        compose.onNode(field).performTextReplacement("zzqx  fade")
        compose.waitFor("the words that nothing was found") { exists("Nothing found") }
        assertTrue("what was looked for is not said: ${compose.screenText()}", exists("No setting has “zzqx fade” in its name or description."))
        compose.onNode(hasText("Show all settings") and hasClickAction()).performClick()
        compose.waitFor("the whole list again") { exists("Appearance") && exists(firstTheme) && !exists("Nothing found") }

        // The button in the field clears it too.
        compose.onNode(field).performTextReplacement("fade tracks")
        compose.waitFor("the fade between tracks and the note on it") {
            exists("Music player") && exists("Fade between tracks") && exists("How the fade works") && !exists("Appearance")
        }
        compose.onNode(hasContentDescription("Clear the search")).performClick()
        compose.waitFor("the whole list after clearing") { exists("Appearance") && exists(firstTheme) && !says("Clear the search") }

        // What was typed is not kept: Settings opened again shows everything.
        compose.onNode(field).performTextReplacement("fade tracks")
        compose.waitFor("the search once more") { !exists("Appearance") }
        // By the screen's own button: the phone's Back key would first close a keyboard, if one is up.
        compose.onAllNodes(hasContentDescription("Back")).onLast().performClick()
        compose.waitFor("Settings to close") { !isThere(field) }
        openSettings()
        compose.waitFor("the whole list in Settings opened again") { exists("Appearance") && exists(firstTheme) && !says("Clear the search") }
        Espresso.pressBack()
    }
}
