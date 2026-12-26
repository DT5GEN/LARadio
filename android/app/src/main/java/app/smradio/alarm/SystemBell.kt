package app.smradio.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.smradio.App
import app.smradio.R
import app.smradio.RadioActivity
import app.smradio.debug.DebugLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The alarms in the system, and the word about a missed one. */
class SystemBell(private val context: Context) : AlarmBell {
    override fun arm(alarm: Alarm, at: Long) {
        try {
            if (!ExactAlarm.set(context, at, pending(alarm.id))) DebugLog.w(AlarmStore.TAG, "точный будильник запрещён системой: зазвонит с опозданием до нескольких минут")
        } catch (t: Throwable) {
            DebugLog.e(AlarmStore.TAG, "система не приняла будильник", t)
        }
    }

    override fun cancel(id: String) { runCatching { ExactAlarm.cancel(context, pending(id)) } }

    private fun pending(id: String) = PendingIntent.getBroadcast(
        context, id.hashCode(), Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.FIRE).putExtra(AlarmReceiver.ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    override fun missed(alarm: Alarm, at: Long) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.alarm_missed_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, RadioActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(
            7403,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_boombox).setContentIntent(open).setAutoCancel(true)
                .setContentTitle(context.getString(R.string.alarm_missed, SimpleDateFormat("HH:mm", Locale.US).format(Date(at))))
                .setContentText(context.getString(R.string.alarm_missed_why)).build(),
        )
    }

    private companion object { const val CHANNEL = "alarm-missed" }
}

/** The time of an alarm has come, or a ring that broke off is looked for. Not exported: only the app's own intents come. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ID) ?: return
        DebugLog.i(AlarmStore.TAG, if (intent.action == WATCH) "проверка: звонок идёт=${AlarmRing.now.value != null}" else "время пришло: $id")
        AlarmService.ring(context, id)
    }

    companion object {
        const val FIRE = "app.smradio.action.ALARM"
        const val WATCH = "app.smradio.action.ALARM_WATCH"
        const val ID = "alarm_id"
    }
}

/** The phone has started (locked or not), the app was updated, the clock or the time zone changed. */
class AlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val why = intent.action?.substringAfterLast('.') ?: return
        (context.applicationContext as? App)?.alarms?.restore(why)
        RingMark(context).resume(context)
    }
}

/**
 * A ring that has begun is written down until it is switched off: when the process dies or the phone restarts, it goes on.
 * [Mark.crashed] is so when it did not come to its end: then the radio, the likely culprit, is not touched.
 */
@android.annotation.SuppressLint("ApplySharedPref") // on the disk at once: the next step may be the crash
class RingMark(context: Context) {
    private val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences("alarm_ring", Context.MODE_PRIVATE)

    fun write(id: String, now: Long = System.currentTimeMillis()) { prefs.edit().putString("id", id).putLong("at", now).commit() }
    fun clear() { prefs.edit().clear().commit() }

    /** the ring that was going on not longer ago than ten minutes */
    fun read(now: Long = System.currentTimeMillis()): String? = prefs.getString("id", null)?.takeIf { now - prefs.getLong("at", 0) in 0..AlarmTime.LATE_MS }

    fun resume(context: Context) {
        if (AlarmRing.now.value == null && goOn(context)) DebugLog.w(AlarmStore.TAG, "звонок оборвался — продолжаю")
    }

    /** True: a ring was going on and is called back in a moment. */
    fun goOn(context: Context): Boolean {
        val id = read() ?: return false
        watch(context, id, System.currentTimeMillis() + 1_000)
        return true
    }

    companion object {
        /** Comes back to a ring that may have broken off by then. */
        fun watch(context: Context, id: String, at: Long) { runCatching { ExactAlarm.setQuietly(context, at, pending(context, id)) } }
        fun unwatch(context: Context) { runCatching { ExactAlarm.cancel(context, pending(context, "")) } }
        private fun pending(context: Context, id: String) = PendingIntent.getBroadcast(
            context, 7404, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.WATCH).putExtra(AlarmReceiver.ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
