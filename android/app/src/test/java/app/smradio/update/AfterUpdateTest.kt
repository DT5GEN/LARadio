package app.smradio.update

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.smradio.App
import app.smradio.BuildConfig
import app.smradio.RadioActivity
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmBootReceiver
import app.smradio.schedule.RecPlan
import app.smradio.schedule.ScheduleBootReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** The app has just been updated: an update takes its alarms away from the system. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru")
class AfterUpdateTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val replaced = Intent(Intent.ACTION_MY_PACKAGE_REPLACED)
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val hour = 3_600_000L

    @Test fun `the system tells it to all who have to know`() {
        val told = app.packageManager.queryBroadcastReceivers(Intent(replaced).setPackage(app.packageName), 0).map { it.activityInfo.name.substringAfterLast('.') }
        assertTrue("$told", told.containsAll(listOf("AlarmBootReceiver", "ScheduleBootReceiver", "UpdateDoneReceiver")))
    }

    @Test fun `the schedule and the alarm are set again`() {
        val now = System.currentTimeMillis()
        app.container.recording.schedule.add(RecPlan("p", "s", "Station", startMs = now + hour, durationMin = 30))
        app.alarms.save(Alarm(id = "a", hour = 7, minute = 0, enabled = true, due = now + 2 * hour))
        while (alarms.nextScheduledAlarm != null) Unit
        assertTrue(alarms.scheduledAlarms.isEmpty())
        ScheduleBootReceiver().onReceive(app, replaced)
        AlarmBootReceiver().onReceive(app, replaced)
        val set = alarms.scheduledAlarms.map { it.triggerAtTime }
        assertTrue("the recording", now + hour in set)
        assertTrue("the alarm, at its own hour", app.alarms.items.value.single().due!! in set)
    }

    @Test fun `it says so once and the file goes`() {
        val file = File(app.noBackupFilesDir, "update/${BuildConfig.VERSION_CODE}.apk").apply { parentFile!!.mkdirs(); writeText("x") }
        app.container.updateStore.installing = BuildConfig.VERSION_CODE.toLong()
        UpdateDoneReceiver().onReceive(app, replaced)
        assertEquals("it tries to open itself", RadioActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        assertTrue("nothing is said before it is seen that it did not", notes.allNotifications.isEmpty())
        idle()
        val note = notes.allNotifications.single()
        assertEquals("Обновлено до ${BuildConfig.VERSION_NAME.substringBefore('-')}", shadowOf(note).contentTitle)
        assertEquals("it pops up", NotificationManager.IMPORTANCE_HIGH, app.getSystemService(NotificationManager::class.java).getNotificationChannel(note.channelId).importance)
        assertTrue(!file.exists())
        notes.setNotificationsEnabled(true)
        UpdateNotes.opened(app)
        assertTrue("the app is opened by its icon", notes.allNotifications.isEmpty())
        UpdateDoneReceiver().onReceive(app, replaced)
        idle()
        assertTrue("another install, by cable", notes.allNotifications.isEmpty())
    }

    @Test fun `opened by itself it does not say so`() {
        app.container.updateStore.installing = BuildConfig.VERSION_CODE.toLong()
        UpdateDoneReceiver().onReceive(app, replaced)
        app.container.visibility.set(true)
        idle()
        assertTrue(notes.allNotifications.isEmpty())
    }

    @Test fun `the download stays quiet`() {
        UpdateNotes.waiting(app, UpdateState(stage = UpdateStage.READY))
        val channel = notes.allNotifications.single().channelId
        assertEquals(NotificationManager.IMPORTANCE_LOW, app.getSystemService(NotificationManager::class.java).getNotificationChannel(channel).importance)
        UpdateNotes.opened(app)
        assertEquals("it still waits for the press", 1, notes.allNotifications.size)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(UpdateDoneReceiver.LOOK_MS + 100, TimeUnit.MILLISECONDS)

    @Test fun `what the system answers`() {
        assertNull(InstallAnswerReceiver.answerOf(PackageInstaller.STATUS_SUCCESS))
        assertEquals(
            listOf(InstallAnswer.REFUSED, InstallAnswer.NO_SPACE, InstallAnswer.CONFLICT, InstallAnswer.INVALID, InstallAnswer.FAILED, InstallAnswer.FAILED),
            listOf(PackageInstaller.STATUS_FAILURE_ABORTED, PackageInstaller.STATUS_FAILURE_STORAGE, PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INVALID, PackageInstaller.STATUS_FAILURE_BLOCKED, 99).map(InstallAnswerReceiver::answerOf),
        )
    }

    @Test fun `the phone as an update sees it`() {
        val phone = SystemUpdatePhone(app)
        assertEquals(app.packageName, phone.mine.name)
        assertNull("nothing goes on", phone.hold())
        app.alarms.save(Alarm(id = "a", hour = 7, minute = 0, enabled = true, due = System.currentTimeMillis() + 60_000))
        assertEquals(InstallHold.ALARM_SOON, phone.hold())
        assertNull("not an app", phone.appIn(File(app.cacheDir, "x").apply { writeText("x") }))
        assertEquals("the one for a kind that cannot be read is the usual", FileKind.USUAL, phone.kind())
    }

    @Test fun `the store remembers`() {
        SharedUpdateStore(app).apply { on = false; looked = 5; later = 6; known = "k"; installing = 7 }
        SharedUpdateStore(app).apply { assertEquals(listOf(false, 5L, 6L, "k", 7L), listOf(on, looked, later, known, installing)) }
    }
}
