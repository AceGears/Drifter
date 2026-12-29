package com.acegears.drifter.app

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Places the widget in a host, as a launcher does, and looks at what it draws. The host is
 * this test, allowed to place widgets by the same switch Android gives launchers.
 */
@RunWith(AndroidJUnit4::class)
class WidgetRenderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val manager = AppWidgetManager.getInstance(appContext)

    private fun shell(command: String) {
        // The command's output has to be read to its end for the command to have finished.
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }

    /** Every word in a view and below it: what is shown and what a screen reader would say. */
    private fun words(view: View, into: MutableList<String> = ArrayList()): List<String> {
        view.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(into::add)
        if (view is TextView) view.text?.toString()?.takeIf { it.isNotBlank() }?.let(into::add)
        if (view is ViewGroup) for (index in 0 until view.childCount) words(view.getChildAt(index), into)
        return into
    }

    @Test
    fun theWidgetDrawsItsControlsInAHost() {
        assumeTrue("this device has no home-screen widgets", appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS))
        shell("appwidget grantbind --package ${appContext.packageName} --user 0")
        val provider = manager.getInstalledProvidersForPackage(appContext.packageName, null).single()

        val host = AppWidgetHost(appContext, 4711)
        val id = host.allocateAppWidgetId()
        var view: AppWidgetHostView? = null
        try {
            // The size of a 4 × 2 widget, so that the layout with the full row of controls is drawn.
            val size = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 300)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 140)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
            }
            assumeTrue("Android did not let this test place a widget", manager.bindAppWidgetIdIfAllowed(id, provider.provider, size))
            instrumentation.runOnMainSync {
                host.startListening()
                view = host.createView(appContext, id, provider)
            }

            // Glance draws in the background and sends the result to the host.
            var seen = emptyList<String>()
            val deadline = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < deadline) {
                instrumentation.runOnMainSync { seen = words(view!!) }
                if (seen.any { it == "Tap to choose music" || it == "Play" || it == "Pause" }) break
                Thread.sleep(500)
            }
            // Either nothing has been played yet, and the widget says so, or it shows its controls.
            val idle = "Drifter" in seen && "Tap to choose music" in seen
            val controls = ("Play" in seen || "Pause" in seen) && "Next track" in seen && "Previous track" in seen
            assertTrue("the widget drew: $seen", idle || controls)
        } finally {
            instrumentation.runOnMainSync { host.stopListening() }
            host.deleteAppWidgetId(id)
        }
    }
}
