package app.smradio.playback.rec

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.smradio.App
import app.smradio.MainActivity
import app.smradio.R
import app.smradio.debug.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while a song is finished in the background after the listener switched away (D-067):
 * the player may be paused or the app swiped away, and without a foreground service Android may kill the process
 * and lose the file. Started by [App] when [RecState.background] appears, stops itself when it is gone
 * ([RecKeepAlive]). The notification shows the song and "stop and save".
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class BackgroundRecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watch: Job? = null
    private var shown: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val recorder = (application as App).container.recording.recorder
        shown = recorder.state.value.background
        // a foreground service must call startForeground() right away
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(shown),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (t: Throwable) {
            DebugLog.w("Rec", "фон: не удалось показать уведомление сервиса: ${t.message}")
        }
        if (intent?.action == ACTION_STOP) {
            DebugLog.i("Rec", "фон: «остановить» из уведомления")
            recorder.stopBackground()
        }
        if (watch == null) watch = scope.launch {
            recorder.state.map { it.background }.distinctUntilChanged().collect { b ->
                when (RecKeepAlive.next(b, running = true, shown = shown)) {
                    RecKeepAlive.Action.UPDATE -> {
                        shown = b
                        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(b))
                    }
                    RecKeepAlive.Action.STOP -> {
                        DebugLog.i("Rec", "фон: песня сохранена, сервис остановлен")
                        ServiceCompat.stopForeground(this@BackgroundRecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                    else -> Unit
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(title: String?): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.bg_rec_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 2, Intent(this, BackgroundRecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.bg_rec_title))
            .setContentText(title.orEmpty())
            .setContentIntent(open)
            .addAction(0, getString(R.string.bg_rec_stop), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        /** the service is up (one process, read on the main thread and by the starter) */
        @Volatile var running = false
            private set

        private const val ACTION_STOP = "app.smradio.STOP_BACKGROUND_REC"
        private const val CHANNEL = "background-rec"
        private const val NOTIFICATION_ID = 7302

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, BackgroundRecordingService::class.java))
                DebugLog.i("Rec", "фон: сервис дописывания запущен")
            } catch (t: Throwable) {
                // Android 12+: not allowed from the background in some cases — the song is still written while the process lives
                DebugLog.w("Rec", "фон: сервис дописывания не запустился: ${t.message}")
            }
        }
    }
}
