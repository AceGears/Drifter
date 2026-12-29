package com.acegears.drifter.app

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.designsystem.shortLabel
import com.acegears.drifter.core.model.AppMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Starts the real application and its one activity, as tapping the icon would, and walks
 * the four modes. Before this test existed no line of Drifter had ever run on Android.
 */
@RunWith(AndroidJUnit4::class)
class LaunchSmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val labels = AppMode.entries.map { it.shortLabel }

    /**
     * What each mode shows first: the request for access where nothing has been allowed yet,
     * or the library's own heading where another test has already allowed it.
     */
    private val firstScreens = listOf(
        listOf("Allow access to your music", "Search music"),
        listOf("Music Editor"),
        listOf("Allow access to your videos", "Videos"),
        listOf("Video Editor"),
    )

    private fun tab(index: Int) = compose.onNode(hasText(labels[index]) and isSelectable())

    private fun waitForTabs() {
        compose.waitFor("the four tabs", timeoutMs = 30_000) { compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size >= labels.size }
    }

    private fun waitForText(anyOf: List<String>) {
        compose.waitFor("one of $anyOf") {
            anyOf.any { compose.onAllNodes(hasText(it) or hasContentDescription(it)).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun theFourModesAreThereInTheirFixedOrder() {
        waitForTabs()
        val lefts = labels.indices.map { tab(it).fetchSemanticsNode().boundsInRoot.left }
        assertEquals("tabs are not laid out left to right in mode order", lefts.sorted(), lefts)
        assertEquals(listOf("Music", "Audio edit", "Video", "Video edit"), labels)
    }

    @Test
    fun everyModeOpensAndShowsItsFirstScreen() {
        waitForTabs()
        for (index in labels.indices) {
            tab(index).performClick()
            compose.waitForIdle()
            tab(index).assertIsSelected()
            waitForText(firstScreens[index])
        }
        // And back to the first, so the pager goes both ways.
        tab(0).performClick()
        compose.waitForIdle()
        tab(0).assertIsSelected()
        waitForText(firstScreens[0])
    }

    @Test
    fun turningThePhoneKeepsTheOpenModeAndAllFourTabs() {
        waitForTabs()
        tab(2).performClick()
        compose.waitForIdle()
        try {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitFor("the screen to be wider than tall") {
                val root = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
                root.width > root.height
            }
            waitForTabs()
            tab(2).assertIsSelected()
            for (index in labels.indices) tab(index).assertIsDisplayed()
            waitForText(firstScreens[2])
        } finally {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
        compose.waitFor("the screen to be taller than wide again") {
            val root = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
            root.height > root.width
        }
        tab(2).assertIsSelected()
    }

    @Test
    fun theOpenModeSurvivesTheActivityBeingRebuilt() {
        waitForTabs()
        tab(3).performClick()
        compose.waitForIdle()
        waitForText(firstScreens[3])

        compose.activityRule.scenario.recreate()

        waitForTabs()
        tab(3).assertIsSelected()
        waitForText(firstScreens[3])
    }
}
