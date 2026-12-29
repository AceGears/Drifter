package com.acegears.drifter.app

import android.appwidget.AppWidgetManager
import android.content.pm.PackageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What Android itself says about the installed app: its permissions and what it registered. */
@Suppress("DEPRECATION") // getPackageInfo(String, Int): its replacement needs Android 13.
@RunWith(AndroidJUnit4::class)
class InstalledAppTest {
    private val packages = appContext.packageManager

    @Test
    fun theInstalledAppHasNoInternetPermission() {
        val requested = packages.getPackageInfo(appContext.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        assertFalse("requested: $requested", "android.permission.INTERNET" in requested)
        assertEquals(PackageManager.PERMISSION_DENIED, appContext.checkSelfPermission("android.permission.INTERNET"))
        // And none of the broad ones the specification rules out, nor the two a library would add.
        val ruledOut = listOf(
            "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE", "ACCESS_FINE_LOCATION", "READ_CONTACTS", "READ_PHONE_STATE",
            "ACCESS_NETWORK_STATE", "RECEIVE_BOOT_COMPLETED",
        )
        for (never in ruledOut) {
            assertFalse("requested: $requested", "android.permission.$never" in requested)
        }
    }

    /** Not a promise in a document: Android refuses this app a network socket. */
    @Test
    fun theAppCannotOpenANetworkConnection() {
        try {
            val socket = Os.socket(OsConstants.AF_INET, OsConstants.SOCK_STREAM, 0)
            Os.close(socket)
            fail("Android let the app create an internet socket")
        } catch (refused: ErrnoException) {
            assertTrue("errno ${refused.errno}", refused.errno == OsConstants.EACCES || refused.errno == OsConstants.EPERM)
        }
    }

    @Test
    fun theWidgetIsRegisteredWithItsSettingsScreen() {
        assumeTrue("this device has no home-screen widgets", packages.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS))
        val providers = AppWidgetManager.getInstance(appContext).getInstalledProvidersForPackage(appContext.packageName, null)
        assertEquals("one widget, resizable, not five: $providers", 1, providers.size)
        val widget = providers.single()
        assertTrue(widget.provider.className.endsWith("DrifterWidgetReceiver"))
        assertTrue("" + widget.configure, widget.configure?.className.orEmpty().endsWith("WidgetConfigActivity"))
        assertEquals("the widget must never poll", 0, widget.updatePeriodMillis)
        assertTrue(widget.resizeMode != 0)
    }

    @Test
    fun onlyTheIntendedComponentsCanBeReachedByOtherApps() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val info = packages.getPackageInfo(appContext.packageName, flags)
        val open = buildList {
            info.activities.orEmpty().filter { it.exported && it.permission == null }.forEach { add(it.name) }
            info.services.orEmpty().filter { it.exported && it.permission == null }.forEach { add(it.name) }
            info.receivers.orEmpty().filter { it.exported && it.permission == null }.forEach { add(it.name) }
            info.providers.orEmpty().filter { it.exported && it.readPermission == null }.forEach { add(it.name) }
        }.map { it.substringAfterLast('.') }.sorted()
        assertEquals(
            listOf("DrifterWidgetReceiver", "MainActivity", "MediaButtonReceiver", "PlaybackService", "WidgetConfigActivity"),
            open,
        )
    }
}
