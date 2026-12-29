package com.acegears.drifter.media.export

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.Project
import com.acegears.drifter.core.common.ProjectKind
import com.acegears.drifter.core.testing.TestMedia
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** An empty screen, so that a test can have the test app in front. */
class TestScreen : Activity()

/**
 * Temporary. On the Android 17 emulator a trimmed clip fails to decode in VideoExportTest
 * but not through the app's screens. These tell the possible reasons apart: whether the
 * app has a screen in front, and how long the clip is.
 */
@RunWith(AndroidJUnit4::class)
class Android17ExportProbe {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = ExportEngine(context)

    private fun trimmedExport(name: String, frames: Int): ExportOutcome = runBlocking {
        val source = TestMedia.scratch(context, "$name-source.mp4")
        assumeTrue("no H.264 encoder that takes frames from memory", TestMedia.writeVideo(source, 320, 240, frames = frames))
        val lengthMs = frames * 1000L / 30
        val clip = Clip(source.name, Uri.fromFile(source).toString(), source.name, lengthMs, 500, lengthMs - 300, width = 320, height = 240)
        val project = Project("probe", "Probe", ProjectKind.VIDEO, 0, 0, clips = listOf(clip))
        val output: File = TestMedia.scratch(context, "$name.mp4")
        withTimeout(180_000) { engine.run(project, output) {} }
    }

    @Test
    fun shortClipWithAScreenInFront() {
        assumeTrue("only of interest on Android 17", Build.VERSION.SDK_INT >= 37)
        ActivityScenario.launch(TestScreen::class.java).use {
            val outcome = trimmedExport("probe-front", frames = 45)
            assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        }
    }

    @Test
    fun longerClipWithoutAScreen() {
        assumeTrue("only of interest on Android 17", Build.VERSION.SDK_INT >= 37)
        val outcome = trimmedExport("probe-long", frames = 180)
        assertTrue("export: $outcome", outcome is ExportOutcome.Done)
    }

    @Test
    fun longerClipWithAScreenInFront() {
        assumeTrue("only of interest on Android 17", Build.VERSION.SDK_INT >= 37)
        ActivityScenario.launch(TestScreen::class.java).use {
            val outcome = trimmedExport("probe-long-front", frames = 180)
            assertTrue("export: $outcome", outcome is ExportOutcome.Done)
        }
    }
}
