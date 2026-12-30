package app.smradio.clip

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
import androidx.core.content.ContextCompat
import app.smradio.App
import app.smradio.R
import app.smradio.RadioActivity
import app.smradio.debug.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** A file is being made now: how far it is, in percent, and how to end it. */
class ClipWork {
    val percent = MutableStateFlow<Int?>(null)
    @Volatile var cancel: () -> Unit = {}
}

/** Keeps the process alive while a video is made: the listener may leave the app meanwhile. Stops by itself. */
class ClipService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watched = false
    /** with the screen off the phone would fall asleep in the middle of a long video */
    private val awake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "smradio:clip").apply { setReferenceCounted(false) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val work = (application as App).container.clip.work
        try {
            ServiceCompat.startForeground(this, NOTE, note(work.percent.value ?: 0), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        } catch (t: Throwable) {
            DebugLog.w(ClipMaker.TAG, "не показано уведомление сборки: ${t.message}")
        }
        if (intent?.action == CANCEL) work.cancel()
        if (watched) return START_NOT_STICKY
        watched = true
        awake.acquire(LONGEST_MS)
        scope.launch {
            work.percent.collect { p ->
                if (p != null) getSystemService(NotificationManager::class.java).notify(NOTE, note(p))
                else { ServiceCompat.stopForeground(this@ClipService, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() }
            }
        }
        return START_NOT_STICKY
    }

    private fun note(percent: Int): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.clip_channel), NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_boombox)
            .setContentTitle(getString(R.string.clip_making, percent)).setProgress(100, percent, false).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 7601, Intent(this, RadioActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, getString(R.string.update_cancel), PendingIntent.getService(this, 7602, Intent(this, ClipService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }

    companion object {
        private const val NOTE = 7601
        private const val LONGEST_MS = 60 * 60_000L
        private const val CHANNEL = "clip"
        private const val CANCEL = "app.smradio.STOP_CLIP"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, ClipService::class.java))
            } catch (t: Throwable) {
                // it is still made while the process lives
                DebugLog.w(ClipMaker.TAG, "сервис сборки не запустился: ${t.message}")
            }
        }
    }
}
