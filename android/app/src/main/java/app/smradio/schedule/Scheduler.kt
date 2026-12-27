package app.smradio.schedule

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import app.smradio.App
import app.smradio.alarm.ExactAlarm
import app.smradio.debug.DebugLog

/**
 * Alarms for scheduled recordings. setAlarmClock() is exact even in Doze and needs no special permission
 * (the system shows the usual "alarm" icon in the status bar while one is set).
 */
object Scheduler {
    const val ACTION_FIRE = "app.smradio.action.FIRE_PLAN"
    const val EXTRA_ID = "plan_id"

    fun arm(context: Context, plan: RecPlan, now: Long = System.currentTimeMillis()) {
        cancel(context, plan.id)
        if (!plan.enabled) return
        val next = plan.nextStart(now) ?: return
        val at = maxOf(next, now + 2_000) // already running (e.g. after a reboot): start right away
        try {
            if (!ExactAlarm.set(context, at, firePending(context, plan.id))) {
                DebugLog.w("Schedule", "точный будильник запрещён системой — запись «${plan.stationName}» начнётся с опозданием до нескольких минут")
            }
            DebugLog.i("Schedule", "будильник поставлен: ${plan.stationName} на ${java.text.SimpleDateFormat("EEE d MMM HH:mm:ss", java.util.Locale("ru")).format(java.util.Date(at))}")
        } catch (t: Throwable) {
            Log.w("Scheduler", "arm failed", t)
            DebugLog.e("Schedule", "запись по расписанию не поставлена: ${t.message}")
        }
    }

    fun cancel(context: Context, id: String) {
        try { ExactAlarm.cancel(context, firePending(context, id)) } catch (_: Throwable) { }
    }

    private fun firePending(context: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        context, id.hashCode(),
        Intent(context, ScheduleFireReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/** Alarm went off: start the recording service. Not exported: only our own PendingIntent can reach it. */
class ScheduleFireReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(Scheduler.EXTRA_ID) ?: return
        DebugLog.i("Schedule", "будильник сработал: план $id — запускаю запись")
        try {
            ContextCompat.startForegroundService(
                context, Intent(context, ScheduledRecordingService::class.java).putExtra(Scheduler.EXTRA_ID, id)
            )
        } catch (t: Throwable) {
            Log.w("ScheduleFire", "cannot start service", t)
            DebugLog.e("Schedule", "не удалось запустить сервис записи: ${t.message}")
        }
    }
}

/** After a reboot and after an update of the app the alarms are gone: restore them. */
class ScheduleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            (context.applicationContext as? App)?.container?.recording?.schedule?.armAll()
        }
    }
}
