package com.acegears.drifter.app

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry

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

/** Allows what the user would allow in Android's own dialogs, without the dialogs. */
internal fun allow(vararg permissions: String) {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    permissions.forEach { automation.grantRuntimePermission(appContext.packageName, it) }
}

internal val readAudioPermission: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

internal val readVideoPermission: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
