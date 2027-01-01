package com.acegears.drifter.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import com.acegears.drifter.core.testing.TestMedia
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The equalizer's screen, through the screen: what each control does to what the screen
 * says. A band's slider, a ready-made setting, Reset, and a setting of one's own saved under
 * a name and deleted again, which asks first. What the settings do to the sound is measured
 * in `EqualizerSoundTest`; that the screen and the player share one set of settings is the
 * app's wiring (`AudioEffectsController`), which this test goes through.
 */
@RunWith(AndroidJUnit4::class)
class EqualizerScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null
    private val tone = "Drifter test equalizer"
    private val folder = "Music/DrifterTest"
    private val preset = "Drifter test preset"

    @Before
    fun putASoundOnThePhone() {
        assumeTrue("this test adds a file to the media library the Android 10 way", canAddToLibrary)
        allow(readAudioPermission)
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", folder, tone)
        emptyTheQueue()
        val file = TestMedia.scratch(appContext, "equalizer-tone.wav")
        TestMedia.writeWav(file, TestMedia.toneSamples(44_100 * 8, 44_100, 2), 44_100, 2)
        TestMedia.addToLibrary(appContext, file, "$tone.wav", "audio/x-wav", folder)
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tidyUp() {
        if (!canAddToLibrary) return
        emptyTheQueue()
        scenario?.close()
        TestMedia.removeFromLibrary(appContext, "audio/x-wav", folder, tone)
    }

    private fun isThere(what: SemanticsMatcher) = compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()

    private fun shows(text: String) = isThere(hasText(text))

    /** The slider a screen reader calls [name], saying [value]. */
    private fun slider(name: String, value: String) =
        hasContentDescription(name) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

    private fun pressThe(what: SemanticsMatcher) {
        val node = compose.onAllNodes(what).onFirst()
        compose.bringIntoView(node)
        node.performClick()
    }

    private fun press(text: String) = pressThe(hasText(text) and hasClickAction())

    private fun set(name: String, value: Float) {
        val node = compose.onAllNodes(hasContentDescription(name) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).onFirst()
        compose.bringIntoView(node)
        node.performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
    }

    @Test
    fun theEqualizersControlsDoWhatTheySayAndASettingOfOnesOwnIsSavedAndDeleted() {
        compose.waitFor("the four tabs") { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= 4 }
        compose.onNode(hasText(AppMode.MUSIC_PLAYER.shortLabel) and isSelectable()).performClick()
        compose.waitFor("the tone on the music home", timeoutMs = 60_000) { shows(tone) }
        val play = hasText("Play") or hasContentDescription("Play")
        compose.waitFor("a Play button") { isThere(play) }
        compose.onAllNodes(play).onFirst().performClick()
        compose.waitFor("the player to say it is playing") { isThere(hasContentDescription("Pause")) }
        onPlayer { it.pause() }
        // Now Playing, by the name in the mini player (the lowest one on screen).
        val names = compose.onAllNodes(hasText(tone), useUnmergedTree = true)
        val lowest = names.fetchSemanticsNodes().withIndex().maxByOrNull { it.value.boundsInRoot.top }!!.index
        names[lowest].performClick()
        compose.waitFor("Now Playing") { shows("Now playing") && shows("Equalizer") }
        press("Equalizer")
        compose.waitFor("the equalizer") { shows("Audio enhancement") && isThere(hasContentDescription("Frequency response curve")) }

        // Switched on if it is not (an earlier test may have left it either way), and everything at nought.
        val switch = hasText("Audio enhancement") and hasClickAction()
        val wasOn = isThere(switch and isOn())
        if (!wasOn) pressThe(switch)
        compose.waitFor("the equalizer to be switched on") { isThere(switch and isOn()) && isThere(hasContentDescription("1 kHz") and isEnabled()) }
        press("Reset")
        compose.waitFor("every band at nought after Reset") { isThere(slider("1 kHz", "0.0 dB")) && isThere(slider("31 Hz", "0.0 dB")) }
        try {
            // A band's slider: set by a screen reader's "set value", said in decibels beside it.
            set("1 kHz", -12f)
            compose.waitFor("the 1 kHz band to say -12 dB") { isThere(slider("1 kHz", "-12.0 dB")) && shows("-12.0 dB") }
            // No ready-made setting is the one in use now.
            compose.waitFor("no ready-made setting to be marked") { !isThere(hasText("Flat") and isSelected()) }

            // A ready-made setting puts every band where it says, and is marked as the one in use.
            press("Bass boost")
            compose.waitFor("the bands of Bass boost") {
                isThere(slider("31 Hz", "+6.0 dB")) && isThere(slider("62 Hz", "+5.0 dB")) && isThere(slider("1 kHz", "0.0 dB"))
            }
            compose.waitFor("Bass boost to be marked as in use") { isThere(hasText("Bass boost") and isSelected()) }

            // The tone controls are not part of a ready-made setting, and Reset puts them back too.
            set("Preamp", -3f)
            compose.waitFor("the preamp to say -3 dB") { isThere(slider("Preamp", "-3.0 dB")) }

            // Left and come back to: the screen says what the player has, not what it was opened with.
            Espresso.pressBack()
            compose.waitFor("Now Playing after the equalizer") { shows("Now playing") && !shows("Audio enhancement") }
            press("Equalizer")
            compose.waitFor("the equalizer again, as it was left") {
                isThere(slider("31 Hz", "+6.0 dB")) && isThere(slider("Preamp", "-3.0 dB")) && isThere(switch and isOn())
            }

            // A setting of one's own: the bands as they are now, under a name.
            set("1 kHz", 4f)
            compose.waitFor("the 1 kHz band to say +4 dB") { isThere(slider("1 kHz", "+4.0 dB")) }
            // The row of settings: the last row in the tree that scrolls sideways and builds only what is near (the home under this screen has one too).
            val row = compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).onLast()
            row.performScrollToNode(hasText("Save as preset"))
            press("Save as preset")
            val nameField = hasSetTextAction() and hasText("Name")
            compose.waitFor("the dialog that asks for a name") { isThere(nameField) }
            compose.onNode(nameField).performTextReplacement(preset)
            compose.onNode(hasText("Save") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            // The button that deletes it is there once it is saved; its place in the row may be out of sight.
            compose.waitFor("a button that deletes the new setting") { shows("Delete preset \"$preset\"") }
            row.performScrollToNode(hasText(preset))
            compose.waitFor("the new setting in the row, marked as in use") { isThere(hasText(preset) and isSelected()) }

            // Another setting chosen and the saved one chosen again: its bands come back.
            row.performScrollToNode(hasText("Flat"))
            press("Flat")
            compose.waitFor("Flat") { isThere(slider("1 kHz", "0.0 dB")) && isThere(slider("31 Hz", "0.0 dB")) && !shows("Delete preset \"$preset\"") }
            row.performScrollToNode(hasText(preset))
            press(preset)
            compose.waitFor("the saved setting's bands") { isThere(slider("1 kHz", "+4.0 dB")) && isThere(slider("31 Hz", "+6.0 dB")) }

            // Deleting asks first, says the sound stays, and takes the setting out of the row only.
            press("Delete preset \"$preset\"")
            compose.waitFor("the question") { shows("Delete preset \"$preset\"?") && shows("The preset is removed from the list. The sound stays as it is now.") }
            compose.onNode(hasText("Delete") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            compose.waitFor("the setting to be gone from the row and the bands to stay") {
                !isThere(hasText(preset)) && !shows("Delete preset \"$preset\"") && isThere(slider("1 kHz", "+4.0 dB"))
            }
        } finally {
            // As nobody's: a saved setting of the test's deleted if it is still there, everything at nought, the switch as it was found.
            runCatching {
                if (shows("Delete preset \"$preset\"")) {
                    press("Delete preset \"$preset\"")
                    compose.waitFor("the question") { shows("Delete preset \"$preset\"?") }
                    compose.onNode(hasText("Delete") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
                }
                press("Reset")
                compose.waitFor("everything at nought") { isThere(slider("1 kHz", "0.0 dB")) && isThere(slider("Preamp", "0.0 dB")) }
                if (!wasOn) pressThe(switch)
                compose.waitForIdle()
                // The settings are saved a moment after the last change.
                Thread.sleep(900)
            }
        }
    }
}
