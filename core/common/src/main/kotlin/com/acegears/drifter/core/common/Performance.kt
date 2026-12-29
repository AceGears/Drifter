package com.acegears.drifter.core.common

/** The performance profile chosen in Settings. Saved as [key]. */
enum class PerformanceMode(val key: String) {
    AUTOMATIC("automatic"),
    BATTERY_SAVER("battery_saver"),
    BALANCED("balanced"),
    HIGH_PERFORMANCE("high_performance"),
    ;

    companion object {
        fun fromKey(key: String): PerformanceMode = entries.firstOrNull { it.key == key } ?: AUTOMATIC
    }
}

/**
 * What the phone is going through right now. [thermal] is Android's scale
 * (`PowerManager.THERMAL_STATUS_*`): 0 none, 1 light, 2 moderate, 3 severe … 6 shutdown.
 * [heavyWork] is an export or a recording in progress.
 */
data class DeviceLoad(val batterySaver: Boolean = false, val thermal: Int = 0, val heavyWork: Boolean = false)

/**
 * What decoration may run. [visualizerEvery] is 0 for none, 1 for every screen frame, 2 for
 * every second one. [reduceMotion] asks the whole interface to keep fades and drop movement.
 * Nothing here touches playback, editing or exporting themselves: only what is drawn for show.
 */
data class PerformancePlan(val visualizerEvery: Int = 1, val reduceMotion: Boolean = false) {
    /** Whether the visualizer is redrawn on screen frame number [frame]. */
    fun drawsOn(frame: Long): Boolean = visualizerEvery > 0 && frame % visualizerEvery == 0L
}

/** Turns the chosen mode and the phone's state into a [PerformancePlan]. */
object PerformancePolicy {
    const val THERMAL_MODERATE = 2
    const val THERMAL_SEVERE = 3

    private val minimal = PerformancePlan(visualizerEvery = 0, reduceMotion = true)
    private val paused = PerformancePlan(visualizerEvery = 0)
    private val half = PerformancePlan(visualizerEvery = 2)
    private val full = PerformancePlan(visualizerEvery = 1)

    fun plan(mode: PerformanceMode, load: DeviceLoad): PerformancePlan = when {
        // Heat and the phone's own battery saver are not the user's to overrule from here.
        load.thermal >= THERMAL_SEVERE || load.batterySaver || mode == PerformanceMode.BATTERY_SAVER -> minimal
        mode == PerformanceMode.HIGH_PERFORMANCE -> if (load.thermal >= THERMAL_MODERATE) half else full
        load.heavyWork -> paused
        mode == PerformanceMode.BALANCED || load.thermal >= THERMAL_MODERATE -> half
        else -> full
    }
}
