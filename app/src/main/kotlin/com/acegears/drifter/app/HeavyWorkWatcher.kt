package com.acegears.drifter.app

import com.acegears.drifter.core.datastore.PerformanceMonitor
import com.acegears.drifter.media.capture.ScreenRecorder
import com.acegears.drifter.media.capture.ScreenStatus
import com.acegears.drifter.media.export.ExportRepository
import com.acegears.drifter.media.export.RecorderStatus
import com.acegears.drifter.media.export.VoiceRecorder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Tells the performance monitor while an export, a voice recording or a screen recording is
 * running, so that decoration can step aside for them. The camera recorder is not watched:
 * it fills the screen, so nothing decorative is showing while it records.
 */
@Singleton
class HeavyWorkWatcher @Inject constructor(
    private val exports: ExportRepository,
    private val voiceRecorder: VoiceRecorder,
    private val screenRecorder: ScreenRecorder,
    private val monitor: PerformanceMonitor,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun start() {
        scope.launch {
            combine(exports.progress, voiceRecorder.state, screenRecorder.state) { export, voice, screen ->
                export != null || voice.status != RecorderStatus.IDLE || screen.status != ScreenStatus.IDLE
            }.distinctUntilChanged().collect { monitor.setHeavyWork(it) }
        }
    }
}
