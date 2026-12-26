package app.smradio.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The list of the alarms: what is asked of the system, and what a restart of the phone does with it. */
class AlarmStoreTest {
    @get:Rule val dir = TemporaryFolder()

    private val said = mutableListOf<String>()
    private val bell = object : AlarmBell {
        override fun arm(alarm: Alarm, at: Long) { said += "arm ${alarm.id} $at" }
        override fun cancel(id: String) { said += "cancel $id" }
        override fun missed(alarm: Alarm, at: Long) { said += "missed ${alarm.id} $at" }
    }
    private fun store() = AlarmStore(dir.root, bell)
    private val now = 1_800_000_000_000L
    private fun set(at: Long) = Alarm(enabled = true, due = at)

    @Test fun `one that is on is set in the system, one that is off is taken back`() {
        val s = store()
        s.save(set(now + 5_000))
        s.save(AlarmTime.disable(s.find("alarm")!!))
        assertEquals(listOf("arm alarm ${now + 5_000}", "cancel alarm"), said)
        assertFalse(store().find("alarm")!!.enabled)
    }

    @Test fun `it is there after a restart and set anew`() {
        store().save(AlarmTime.enable(Alarm(days = setOf(1)), now))
        said.clear()
        val s = store()
        s.restore("test", now)
        assertEquals(listOf("arm alarm ${s.find("alarm")!!.due}"), said)
    }

    @Test fun `late by less than ten minutes it rings, later it is missed and said so`() {
        store().save(set(now))
        said.clear()
        store().restore("test", now + 60_000)
        assertEquals("the usual way, a moment later", listOf("arm alarm ${now + 62_000}"), said)
        said.clear()
        store().restore("test", now + 11 * 60_000)
        assertEquals(listOf("missed alarm $now", "cancel alarm"), said)
        assertFalse(store().find("alarm")!!.enabled)
    }

    @Test fun `ten minutes more stands beside the alarm and leaves when it has rung`() {
        val s = store()
        val daily = AlarmTime.enable(Alarm(days = (1..7).toSet()), now)
        s.save(daily)
        s.save(AlarmTime.snooze(daily.copy(id = AlarmBook.AGAIN, days = emptySet()), now))
        assertEquals(daily, s.find("alarm"))
        assertTrue(s.find(AlarmBook.AGAIN)!!.snoozed)
        s.save(AlarmTime.passed(s.find(AlarmBook.AGAIN)!!, now + 600_000))
        assertNull(s.find(AlarmBook.AGAIN))
        assertEquals(daily, store().find("alarm"))
    }

    @Test fun `a spoilt file is an empty list`() {
        File(dir.root, "alarms.json").writeText("{oops")
        assertTrue(store().items.value.isEmpty())
    }
}
