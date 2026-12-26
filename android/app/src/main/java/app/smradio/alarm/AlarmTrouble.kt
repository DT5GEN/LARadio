package app.smradio.alarm

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.app.NotificationManagerCompat
import app.smradio.R
import app.smradio.debug.DebugLog

/** What the phone does not allow, so that the ring would be late or not seen; [open] leads to where it is allowed. */
enum class AlarmTrouble(@StringRes val text: Int) {
    NOTIFICATIONS(R.string.alarm_need_notifications),
    FULL_SCREEN(R.string.alarm_need_full_screen),
    EXACT(R.string.alarm_need_exact);

    fun open(context: Context) {
        val app = Uri.fromParts("package", context.packageName, null)
        val page = when (this) {
            NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            FULL_SCREEN -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app)
            EXACT -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)
        }
        DebugLog.i(AlarmStore.TAG, "разрешение $name: открываю настройку")
        runCatching { context.startActivity(page) }.recoverCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
    }

    companion object {
        fun find(context: Context): List<AlarmTrouble> = buildList {
            val nm = context.getSystemService(NotificationManager::class.java)
            AlarmService.channel(context)
            val muted = nm.getNotificationChannel(AlarmService.CHANNEL)?.importance?.let { it < NotificationManager.IMPORTANCE_HIGH } == true
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled() || muted) add(NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) add(FULL_SCREEN)
            if (!ExactAlarm.allowed(context)) add(EXACT)
        }
    }
}
