package com.acegears.drifter.media.export

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.acegears.drifter.core.common.ExportEta
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps Drifter alive while exports run. It shows one notification with the progress of the
 * current export and a Cancel button, holds the processor awake, and stops as soon as the
 * queue is empty. It is not exported: only Drifter can start it.
 */
@AndroidEntryPoint
class ExportService : Service() {

    @Inject lateinit var coordinator: ExportCoordinator

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null
    private var runAgain = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastPercent = Int.MIN_VALUE
    private var lastWords: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            val id = intent.getLongExtra(EXTRA_ID, -1)
            if (id >= 0) coordinator.cancelRunning(id)
            // A cancel that arrives with nothing running still has to satisfy the system's
            // rule that a service started this way shows itself; the loop below ends at once.
        }
        if (!enterForeground()) {
            // Nothing can run. Say so on the exports themselves instead of leaving them
            // waiting for ever (unless a loop that did get to start is still working).
            if (loop?.isActive == true) return START_NOT_STICKY
            scope.launch {
                coordinator.abandonQueue("Android did not let this export start. Open Drifter and run it again.")
                stopSelf()
            }
            return START_NOT_STICKY
        }
        pump()
        // Not restarted with a stale request if the system kills it: the app marks unfinished
        // exports as interrupted on its next start, and the user decides whether to run them again.
        return START_NOT_STICKY
    }

    /** Android 15 and later stop this kind of service after six hours in a day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        scope.cancel()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    /** Starts the queue loop, or tells a loop that is about to end to look once more. */
    private fun pump() {
        if (loop?.isActive == true) {
            runAgain = true
            return
        }
        acquireWakeLock()
        loop = scope.launch {
            try {
                do {
                    runAgain = false
                    coordinator.runQueue(::showProgress, ::showResult)
                } while (runAgain)
            } finally {
                releaseWakeLock()
            }
            ServiceCompat.stopForeground(this@ExportService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun enterForeground(): Boolean {
        val type = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        return try {
            val notification = notification("Preparing export", -1, -1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                // Not through ServiceCompat: it only passes on the types Android 14 knew and
                // drops mediaProcessing, and a start without a type is refused. (Found by the
                // emulator tests on Android 15 and 16: no export ever started there.)
                startForeground(NOTIFICATION_ID, notification, type)
            } else {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            }
            true
        } catch (_: IllegalStateException) {
            // Android refused a foreground start (the app was not in front). The queued
            // exports stay queued and are reported as interrupted at the next launch.
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun showProgress(title: String, percent: Int) {
        // Progress arrives twice a second; the notification only needs whole-percent steps.
        // What is left is said in minutes, so it changes the words far less often than it is worked out.
        val running = coordinator.progress.value
        val words = ExportEta.brief(percent, running?.leftMs.takeIf { running?.percent == percent })
        if (percent == lastPercent && words == lastWords) return
        lastPercent = percent
        lastWords = words
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification("Exporting $title", percent, running?.jobId ?: -1, words))
    }

    /** A second, dismissable notification saying how the last export ended. Unseen without the notification permission. */
    private fun showResult(title: String, succeeded: Boolean, detail: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_export)
            .setContentTitle(if (succeeded) "Export finished" else "Export failed")
            .setContentText(if (succeeded) title else "$title: $detail")
            .setAutoCancel(true)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            builder.setContentIntent(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        manager.notify(RESULT_NOTIFICATION_ID, builder.build())
    }

    private fun notification(title: String, percent: Int, jobId: Long, words: String? = ExportEta.brief(percent, null)): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, "Exports", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Progress of files Drifter is exporting"
            manager.createNotificationChannel(channel)
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_export)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // Before the first figure and once the figures have reached the end the bar only shows that work goes on.
            .setProgress(100, percent.coerceIn(0, 100), percent !in 0..99)
        if (words != null) builder.setContentText(words)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            builder.setContentIntent(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        if (jobId >= 0) {
            val cancel = Intent(this, ExportService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, jobId)
            builder.addAction(
                0,
                "Cancel",
                PendingIntent.getService(this, 1, cancel, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        }
        return builder.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        // Encoding must go on with the screen off. Released when the queue is empty, and by
        // the timeout whatever happens.
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "drifter:export").apply { acquire(WAKE_LOCK_LIMIT_MS) }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    companion object {
        const val ACTION_RUN = "com.acegears.drifter.export.action.RUN"
        const val ACTION_CANCEL = "com.acegears.drifter.export.action.CANCEL"
        private const val EXTRA_ID = "export_id"
        private const val CHANNEL_ID = "exports"
        private const val NOTIFICATION_ID = 7201
        private const val RESULT_NOTIFICATION_ID = 7202
        private const val WAKE_LOCK_LIMIT_MS = 6L * 60 * 60 * 1000
    }
}
