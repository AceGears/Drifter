package com.acegears.drifter.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.acegears.drifter.core.common.PerformanceMode
import com.acegears.drifter.core.datastore.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Settings written to the phone's storage come back as they were written. */
@RunWith(AndroidJUnit4::class)
class PreferencesTest {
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
            assertEquals(before.copy(performanceMode = after.performanceMode, reducedMotion = after.reducedMotion), after)
        } finally {
            preferences.setPerformanceMode(before.performanceMode)
            preferences.setReducedMotion(before.reducedMotion)
        }
        assertEquals(before, preferences.preferences.first())
    }
}
