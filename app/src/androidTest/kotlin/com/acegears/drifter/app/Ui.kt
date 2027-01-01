package com.acegears.drifter.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.media.playback.PlaybackService
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal val appContext: Context get() = ApplicationProvider.getApplicationContext()

/** Everything on screen that has words: what is shown and what a screen reader would say. */
internal fun ComposeTestRule.screenText(): String =
    onAllNodes(SemanticsMatcher("anything") { true }).fetchSemanticsNodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
    }.filter { it.isNotBlank() }.distinct().joinToString(" | ")

/** Waits for [condition]; when it does not come, says what was on screen instead. */
internal fun ComposeTestRule.waitFor(what: String, timeoutMs: Long = 20_000, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        waitForIdle()
        if (condition()) return
        Thread.sleep(100)
    }
    throw AssertionError("Waited ${timeoutMs / 1000} s for: $what. On screen: ${screenText()}")
}

/** Runs a command as Android's shell user (what `adb shell` runs as) and waits for it to end. */
internal fun shell(command: String): String {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    // The command's output has to be read to its end for the command to have finished.
    return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { String(it.readBytes()) }
}

/**
 * Allows what the user would allow in Android's own dialogs, without the dialogs. A
 * permission this Android version does not have is simply not granted.
 */
internal fun allow(vararg permissions: String) {
    permissions.forEach { shell("pm grant ${appContext.packageName} $it") }
}

/** Whether tests can put files into the phone's media library the way they do (Android 10 and later). */
internal val canAddToLibrary: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

internal val readAudioPermission: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

internal val readVideoPermission: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

/** Runs [block] with a controller of the playback service, on the thread the player lives on. */
internal fun <T> onPlayer(block: (MediaController) -> T): T {
    val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
    val controller = MediaController.Builder(appContext, token).buildAsync().get(30, TimeUnit.SECONDS)
    var result: Result<T>? = null
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        result = runCatching { block(controller) }
        controller.release()
    }
    return result!!.getOrThrow()
}

/**
 * Stops the music and empties the queue. While something is queued the music home shows
 * the queue, so a test that played something must leave none behind for the next one.
 */
internal fun emptyTheQueue() {
    onPlayer {
        it.stop()
        it.clearMediaItems()
    }
}

private val scrollsVertically = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

/**
 * Every text on screen that does not fit its place, with how: E shortened with an ellipsis,
 * H cut off (words that needed another line and did not get one).
 */
internal fun ComposeTestRule.cutOffText(): List<String> {
    val texts = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
    return runOnIdle {
        texts.mapNotNull { node ->
            val layouts = ArrayList<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            val layout = layouts.firstOrNull() ?: return@mapNotNull null
            val words = node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
            val how = buildString {
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) append('E')
                if (layout.multiParagraph.didExceedMaxLines || layout.multiParagraph.height - layout.size.height > 1f) append('H')
            }
            // Where it is and what it needed, for whoever reads a failure: the text alone does not say which place.
            val at = node.boundsInRoot
            val where = "${layout.size.width}×${layout.size.height} px at ${at.left.toInt()},${at.top.toInt()}, needs ${layout.multiParagraph.width.toInt()}×${layout.multiParagraph.height.toInt()}"
            if (how.isEmpty() || words.isBlank()) null else "$words [$how] ($where)"
        }
    }
}

/** What is cut off anywhere down the list that is on top, found by scrolling through it. */
internal fun ComposeTestRule.cutOffTextDownTheList(): List<String> {
    val found = LinkedHashSet<String>()
    found += cutOffText()
    repeat(16) {
        // A screen that fits has nothing to scroll.
        runCatching { onAllNodes(scrollsVertically).onLast().performTouchInput { swipeUp() } }
        waitForIdle()
        found += cutOffText()
    }
    return found.toList()
}

/**
 * As [cutOffTextDownTheList], but moved by each list's own scrolling, without a touch: for
 * screens where a swipe means something else (a video's picture, a timeline). Lists under
 * the screen on top are moved too, which harms nothing.
 */
internal fun ComposeTestRule.cutOffTextScrollingWithoutTouch(): List<String> {
    val found = LinkedHashSet<String>()
    found += cutOffText()
    repeat(12) {
        val lists = onAllNodes(scrollsVertically and SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy))
        for (index in 0 until lists.fetchSemanticsNodes().size) {
            runCatching { lists[index].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 700f) } }
        }
        waitForIdle()
        found += cutOffText()
    }
    return found.toList()
}

/**
 * Where the first node that shows [text] lies in its own window: its top, its bottom and the
 * window's height, in points and unclipped. A node laid out below its window's foot is a node
 * all the same (a sheet that has not come up is there for a test, and not for a person); this
 * is how a test tells the two apart. Null when nothing shows the text.
 */
internal fun ComposeTestRule.placeOf(text: String): Triple<Int, Int, Int>? {
    val node = onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull() ?: return null
    var root = node
    while (true) root = root.parent ?: break
    val top = node.positionInRoot.y.roundToInt()
    return Triple(top, top + node.size.height, root.size.height)
}

/** [placeOf] in words, for a report. */
internal fun Triple<Int, Int, Int>?.inWords(): String =
    if (this == null) "nothing shows it" else "from $first to $second in a window $third high"

/** What Android says of the on-screen keyboard (shown or not), in a line; it takes part of a window when it is up. */
internal fun keyboard(): String =
    shell("dumpsys input_method").lineSequence()
        .filter { line -> listOf("inputshown", "imewindowvis", "isimewindowvisible").any { it in line.lowercase() } }
        .map { it.trim().take(140) }
        .distinct()
        .take(3)
        .joinToString(" ; ")
        .ifEmpty { "nothing of the keyboard's state in dumpsys input_method" }

