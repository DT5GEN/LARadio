package app.smradio.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import app.smradio.App
import app.smradio.R
import app.smradio.RadioActivity
import app.smradio.debug.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps the process alive while an update is downloaded: the listener may leave the app and switch the screen off. Stops by itself. */
class UpdateService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val awake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "smradio:update") }
    private var watched = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val updater = (application as App).container.updates
        try {
            ServiceCompat.startForeground(this, UpdateNotes.LOADING, UpdateNotes.loading(this, updater.state.value), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        } catch (t: Throwable) {
            DebugLog.w(Updater.TAG, "не показано уведомление скачивания: ${t.message}")
        }
        if (intent?.action == CANCEL) updater.cancel()
        if (watched) return START_NOT_STICKY
        watched = true
        awake.acquire(LONGEST_MS)
        scope.launch {
            var percent = -1
            updater.state.collect { s ->
                if (s.stage == UpdateStage.LOADING || s.stage == UpdateStage.CHECKING) {
                    if (s.percent != percent) { percent = s.percent; UpdateNotes.show(this@UpdateService, UpdateNotes.LOADING, UpdateNotes.loading(this@UpdateService, s)) }
                } else {
                    ServiceCompat.stopForeground(this@UpdateService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    if (!(application as App).seen) UpdateNotes.waiting(this@UpdateService, s)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }

    companion object {
        internal const val CANCEL = "app.smradio.STOP_UPDATE"
        private const val LONGEST_MS = 60 * 60_000L

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, UpdateService::class.java))
            } catch (t: Throwable) {
                // it is still downloaded while the process lives
                DebugLog.w(Updater.TAG, "сервис скачивания не запустился: ${t.message}")
            }
        }
    }
}

/** The notifications of an update. */
object UpdateNotes {
    const val OPEN = "open-update"
    internal const val LOADING = 7501
    private const val WAITING = 7502
    private const val CHANNEL = "update"

    internal fun show(context: Context, id: Int, note: Notification) = context.getSystemService(NotificationManager::class.java).notify(id, note)

    private fun builder(context: Context, window: Boolean): NotificationCompat.Builder {
        // again each time: its name follows the language
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.update_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, if (window) 7501 else 7502, Intent(context, RadioActivity::class.java).apply { if (window) putExtra(OPEN, true) }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_boombox).setContentIntent(open)
    }

    internal fun loading(context: Context, s: UpdateState): Notification = builder(context, window = true)
        .setContentTitle(context.getString(R.string.update_loading, s.percent)).setContentText(s.info?.version?.let { context.getString(R.string.update_title, it) })
        .setProgress(100, s.percent, false).setOngoing(true).setOnlyAlertOnce(true)
        .addAction(0, context.getString(R.string.update_cancel), PendingIntent.getService(context, 7503, Intent(context, UpdateService::class.java).setAction(UpdateService.CANCEL), PendingIntent.FLAG_IMMUTABLE))
        .build()

    /** The download is over, well or not, and nobody sees the app. */
    internal fun waiting(context: Context, s: UpdateState) {
        val text = when {
            s.problem != null && s.stage == UpdateStage.OFFER -> R.string.update_note_stopped
            s.stage == UpdateStage.READY || s.stage == UpdateStage.PERMISSION -> R.string.update_note_ready
            else -> return
        }
        show(context, WAITING, builder(context, window = true).setContentTitle(context.getString(text)).setContentText(context.getString(R.string.update_note_press)).setAutoCancel(true).build())
    }

    internal fun done(context: Context, version: String) {
        context.getSystemService(NotificationManager::class.java).cancel(WAITING)
        show(context, WAITING, builder(context, window = false).setContentTitle(context.getString(R.string.update_done, version)).setContentText(context.getString(R.string.update_done_open)).setAutoCancel(true).build())
    }
}

/** What the system says of the file it was given. */
class InstallAnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? App ?: return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        DebugLog.i(Updater.TAG, "система: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}")
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // the question of the system
            val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            try { context.startActivity(ask!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {
                DebugLog.e(Updater.TAG, "вопрос системы не открылся", e)
                app.container.updates.answered(InstallAnswer.FAILED)
            }
            return
        }
        answerOf(status)?.let(app.container.updates::answered)
    }

    companion object {
        /** null: installed */
        fun answerOf(status: Int): InstallAnswer? = when (status) {
            PackageInstaller.STATUS_SUCCESS -> null
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallAnswer.REFUSED
            PackageInstaller.STATUS_FAILURE_STORAGE -> InstallAnswer.NO_SPACE
            PackageInstaller.STATUS_FAILURE_CONFLICT -> InstallAnswer.CONFLICT
            PackageInstaller.STATUS_FAILURE_INVALID -> InstallAnswer.INVALID
            else -> InstallAnswer.FAILED
        }
    }
}

/** The app has just been updated. The alarms and the schedule are set anew by receivers of their own. */
class UpdateDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val version = (context.applicationContext as? App)?.container?.updates?.done() ?: return
        DebugLog.i(Updater.TAG, "обновлено до $version")
        UpdateNotes.done(context, version)
    }
}
