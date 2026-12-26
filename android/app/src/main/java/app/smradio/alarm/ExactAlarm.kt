package app.smradio.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.smradio.RadioActivity

/** The clock of the system for the alarm and for the recordings on schedule: exact also while the phone sleeps. */
object ExactAlarm {
    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** False: exact alarms are forbidden (Android 12 can take the permission back), it may come some minutes late. */
    fun set(context: Context, at: Long, fire: PendingIntent): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        val exact = allowed(context)
        if (exact) {
            val show = PendingIntent.getActivity(context, 0, Intent(context, RadioActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), fire)
        } else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        return exact
    }

    /** Without the sign of an alarm in the status bar. */
    fun setQuietly(context: Context, at: Long, fire: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java)
        if (allowed(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
    }

    fun cancel(context: Context, fire: PendingIntent) = context.getSystemService(AlarmManager::class.java).cancel(fire)
}
