package com.acegears.drifter.app

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Drifter's widget placed in a host, as a launcher places it. The host is the test itself,
 * allowed to place widgets by the same switch Android gives launchers.
 */
internal class HostedWidget private constructor(private val host: AppWidgetHost, private val id: Int, private val view: AppWidgetHostView) {

    /** Every word in the widget: what is shown and what a screen reader would say. */
    fun words(): List<String> {
        val found = ArrayList<String>()
        instrumentation.runOnMainSync { collect(view, found) }
        return found
    }

    /** Waits until the widget has drawn something [isReady] accepts; returns what it drew last. */
    fun waitFor(timeoutMs: Long = 60_000, isReady: (List<String>) -> Boolean): List<String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var seen = words()
        while (!isReady(seen) && System.currentTimeMillis() < deadline) {
            Thread.sleep(500)
            seen = words()
        }
        return seen
    }

    /**
     * Presses the control a screen reader would call [description]. False when there is none
     * to press within [timeoutMs]: a widget is drawn again whenever its app says so, and once
     * (Android 14, one run) a button that had just been read was not there to press.
     */
    fun press(description: String, timeoutMs: Long = 10_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            var pressed = false
            instrumentation.runOnMainSync {
                var target: View? = find(view, description)
                // The description is on the picture; the press belongs to the button around it.
                while (target != null && !target.hasOnClickListeners()) target = target.parent as? View
                pressed = target?.performClick() == true
            }
            if (pressed || System.currentTimeMillis() >= deadline) return pressed
            Thread.sleep(250)
        }
    }

    /**
     * The widget as it is drawn, at the size it was placed at: the views draw themselves
     * into memory. A widget's rounded corners are in this picture on every Android version
     * the tests run on (seen from Android 10 to 17; asserted on 8.0 and 9).
     */
    fun picture(): Bitmap {
        var drawn: Bitmap? = null
        instrumentation.runOnMainSync {
            // What the widget's app sent since the view was placed has not been laid out: nothing lays out a view that is on no screen.
            view.measure(
                View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, view.width, view.height)
            drawn = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        return drawn!!
    }

    fun remove() {
        instrumentation.runOnMainSync { host.stopListening() }
        host.deleteAppWidgetId(id)
    }

    private fun collect(from: View, into: MutableList<String>) {
        from.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(into::add)
        if (from is TextView) from.text?.toString()?.takeIf { it.isNotBlank() }?.let(into::add)
        if (from is ViewGroup) for (index in 0 until from.childCount) collect(from.getChildAt(index), into)
    }

    private fun find(from: View, description: String): View? {
        if (from.contentDescription?.toString() == description) return from
        if (from is ViewGroup) {
            for (index in 0 until from.childCount) find(from.getChildAt(index), description)?.let { return it }
        }
        return null
    }

    companion object {
        private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

        /**
         * Places a widget of [widthDp] × [heightDp]. Null where the device has no widgets or
         * Android will not let the test place one.
         */
        fun place(widthDp: Int, heightDp: Int): HostedWidget? {
            if (!appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS)) return null
            shell("appwidget grantbind --package ${appContext.packageName} --user 0")
            val manager = AppWidgetManager.getInstance(appContext)
            val provider = manager.getInstalledProvidersForPackage(appContext.packageName, null).singleOrNull() ?: return null
            val host = AppWidgetHost(appContext, 4711)
            val id = host.allocateAppWidgetId()
            val size = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            }
            if (!manager.bindAppWidgetIdIfAllowed(id, provider.provider, size)) {
                host.deleteAppWidgetId(id)
                return null
            }
            var view: AppWidgetHostView? = null
            instrumentation.runOnMainSync {
                host.startListening()
                view = host.createView(appContext, id, provider).also {
                    // A launcher gives the widget a place of a certain size, and the widget's
                    // view picks the layout that fits it. Here the place is given by laying
                    // the view out at that size; without it the smallest layout is drawn.
                    val scale = appContext.resources.displayMetrics.density
                    val width = (widthDp * scale).toInt()
                    val height = (heightDp * scale).toInt()
                    it.measure(
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                    )
                    it.layout(0, 0, width, height)
                }
            }
            return HostedWidget(host, id, view!!)
        }
    }
}
