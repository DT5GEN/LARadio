package app.smradio.schedule

import android.app.AlarmManager
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Planned recordings (filesDir/plans.json): every change sets or takes away the system alarm. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ScheduleStoreTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val hour = 3_600_000L
    private val now = System.currentTimeMillis()

    private fun plan(id: String, startMs: Long = now + hour, repeat: String = Repeat.NONE, enabled: Boolean = true) =
        RecPlan(id, "s", "Station", startMs = startMs, durationMin = 30, repeat = repeat, enabled = enabled)

    @Test fun `a new plan is kept and wakes the phone at its start`() {
        ScheduleStore(context).add(plan("p"))
        assertEquals(listOf("p"), ScheduleStore(context).items.value.map { it.id })
        assertEquals(now + hour, alarms.nextScheduledAlarm?.triggerAtTime)
    }

    @Test fun `switching a plan off takes its alarm away, on puts it back`() {
        val store = ScheduleStore(context)
        store.add(plan("p"))
        store.setEnabled("p", false)
        assertNull(alarms.nextScheduledAlarm)
        assertEquals(false, store.items.value.single().enabled)
        store.setEnabled("p", true)
        assertEquals(now + hour, alarms.nextScheduledAlarm?.triggerAtTime)
    }

    @Test fun `a removed plan leaves no alarm`() {
        val store = ScheduleStore(context)
        store.add(plan("p"))
        store.remove("p")
        assertTrue(store.items.value.isEmpty())
        assertNull(alarms.nextScheduledAlarm)
    }

    @Test fun `an edited plan keeps its place and moves its alarm`() {
        val store = ScheduleStore(context)
        store.add(plan("p"))
        store.add(plan("q", startMs = now + 5 * hour))
        store.update(plan("p", startMs = now + 2 * hour))
        assertEquals(listOf("p", "q"), store.items.value.map { it.id })
        assertEquals(now + 2 * hour, store.items.value.first().startMs)
        assertEquals(now + 2 * hour, alarms.nextScheduledAlarm?.triggerAtTime)
    }

    @Test fun `an edit of an unknown plan adds it`() {
        val store = ScheduleStore(context)
        store.update(plan("p"))
        assertEquals(listOf("p"), store.items.value.map { it.id })
    }

    @Test fun `after a restart one-time plans that are over go, repeating ones stay`() {
        val store = ScheduleStore(context)
        store.add(plan("over", startMs = now - 5 * hour))
        store.add(plan("daily", startMs = now - 5 * hour, repeat = Repeat.DAILY))
        store.add(plan("later"))
        val restarted = ScheduleStore(context)
        restarted.armAll()
        assertEquals(listOf("daily", "later"), restarted.items.value.map { it.id })
        assertEquals(listOf("daily", "later"), ScheduleStore(context).items.value.map { it.id })
    }

    @Test fun `a broken file reads as no plans`() {
        File(context.filesDir, "plans.json").writeText("[{")
        assertTrue(ScheduleStore(context).items.value.isEmpty())
    }
}
