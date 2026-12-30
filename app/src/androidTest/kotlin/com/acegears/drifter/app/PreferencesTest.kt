package com.acegears.drifter.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.PerformanceMode
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Settings written to the phone's storage come back as they were written. */
@RunWith(AndroidJUnit4::class)
class PreferencesTest {
    /**
     * The app under test is running, and saves what is playing and what is queued whenever
     * that changes, also a moment after an earlier test has emptied its queue (seen once on
     * Android 14: the saved "now playing" was cleared between this test's two readings).
     * Those two are the app's to write and are left out of "nothing else moved".
     */
    private fun UserPreferences.withoutWhatTheAppWrites() = copy(nowPlayingSnapshot = "", queueSnapshot = "")

    private val preferences = UserPreferencesRepository(ApplicationProvider.getApplicationContext())

    @Test
    fun settingsAreSavedAndReadBack() = runBlocking {
        val before = preferences.preferences.first()
        try {
            preferences.setPerformanceMode(PerformanceMode.BALANCED.key)
            preferences.setReducedMotion(!before.reducedMotion)
            val after = preferences.preferences.first()
            assertEquals(PerformanceMode.BALANCED.key, after.performanceMode)
            assertEquals(!before.reducedMotion, after.reducedMotion)
            // Nothing else moved.
            assertEquals(before.copy(performanceMode = after.performanceMode, reducedMotion = after.reducedMotion).withoutWhatTheAppWrites(), after.withoutWhatTheAppWrites())
        } finally {
            preferences.setPerformanceMode(before.performanceMode)
            preferences.setReducedMotion(before.reducedMotion)
        }
        assertEquals(before.withoutWhatTheAppWrites(), preferences.preferences.first().withoutWhatTheAppWrites())
    }
}
