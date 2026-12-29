package com.acegears.drifter.media.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The foreground service Android requires while the screen is being captured. It shows that
 * a recording is going on, offers Stop in its notification, and ends by itself when
 * [ScreenRecorder] is idle again. The recording itself is driven by [ScreenRecorder].
 */
@AndroidEntryPoint
class ScreenRecorderService : Service() {

    @Inject lateinit var recorder: ScreenRecorder

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            recorder.stop()
            // Pressed on a notification left over from a recording that is no longer running.
            if (!watching) stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, "Screen recording", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shown while Drifter is recording the screen"
            manager.createNotificationChannel(channel)
        }
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenRecorderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_record)
            .setContentTitle("Drifter is recording the screen")
            .setContentText("Tap Stop to finish and save")
            .setOngoing(true)
            .addAction(0, "Stop", stop)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            builder.setContentIntent(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && recorder.wantsMicrophone()) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, builder.build(), type)
        } catch (_: IllegalStateException) {
            recorder.abandon("The recording could not be started. Open Drifter and try again.")
            stopSelf()
            return START_NOT_STICKY
        } catch (_: SecurityException) {
            recorder.abandon("Android did not allow the recording to start.")
            stopSelf()
            return START_NOT_STICKY
        }
        // Only now may the screen be captured: Android requires the service to be in the foreground first.
        if (!recorder.begin()) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                recorder.state.first { it.status == ScreenStatus.IDLE }
                ServiceCompat.stopForeground(this@ScreenRecorderService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        // Removed from recents or stopped by Android: finish and save what there is.
        recorder.stop()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL_ID = "screen-recording"
        const val NOTIFICATION_ID = 7302
        const val ACTION_STOP = "com.acegears.drifter.media.capture.STOP_SCREEN_RECORDING"
    }
}
