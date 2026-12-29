package com.acegears.drifter.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.acegears.drifter.media.playback.PlaybackService
import java.util.concurrent.TimeUnit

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
