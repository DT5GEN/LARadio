package app.smradio.alarm

import app.smradio.alarm.AlarmTime.Check
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** When the alarm rings: the days, a phone that was off, a clock or a time zone that changed. */
class AlarmTimeTest {
    private val la = TimeZone.getTimeZone("America/Los_Angeles")
    private val alarm = Alarm(hour = 7, minute = 30)
    private fun at(day: Int, hour: Int, minute: Int = 0, month: Int = Calendar.DECEMBER, year: Int = 2026, zone: TimeZone = la) =
        Calendar.getInstance(zone).apply { clear(); set(year, month, day, hour, minute) }.timeInMillis

    // 26.12.2026 is a Saturday
    @Test fun `once it rings at the next such time`() {
        assertEquals(at(27, 7, 30), AlarmTime.next(alarm, at(26, 22), la))
        assertEquals(at(26, 7, 30), AlarmTime.next(alarm, at(26, 5), la))
        assertEquals("at that very minute: tomorrow", at(27, 7, 30), AlarmTime.next(alarm, at(26, 7, 30), la))
    }

    @Test fun `only on the chosen days`() {
        val weekdays = alarm.copy(days = setOf(1, 2, 3, 4, 5))
        assertEquals("Monday", at(28, 7, 30), AlarmTime.next(weekdays, at(26, 5), la))
        assertEquals("the same day next week", at(33, 7, 30), AlarmTime.next(alarm.copy(days = setOf(6)), at(26, 8), la))
        assertEquals("Sunday", at(27, 7, 30), AlarmTime.next(alarm.copy(days = setOf(7)), at(26, 8), la))
    }

    @Test fun `in the night of the summer time the hour stays`() {
        val morning = AlarmTime.next(alarm, at(13, 22, month = Calendar.MARCH, year = 2027), la)
        assertEquals(at(14, 7, 30, month = Calendar.MARCH, year = 2027), morning)
        val night = alarm.copy(hour = 2, minute = 30)
        val next = AlarmTime.next(night, at(14, 5, month = Calendar.MARCH, year = 2027), la)
        assertEquals("the day after the hour that was not", at(15, 2, 30, month = Calendar.MARCH, year = 2027), next)
    }

    @Test fun `after its time one for once is off, a repeated one waits for the next day`() {
        val once = AlarmTime.enable(alarm, at(26, 22), la)
        assertEquals(at(27, 7, 30), once.due)
        val off = AlarmTime.passed(once, at(27, 7, 30), la)
        assertFalse(off.enabled); assertNull(off.due)
        val daily = AlarmTime.enable(alarm.copy(days = (1..7).toSet()), at(26, 22), la)
        assertEquals(at(28, 7, 30), AlarmTime.passed(daily, at(27, 7, 30), la).due)
    }

    @Test fun `ten minutes more, also for once`() {
        val now = at(27, 7, 31)
        val s = AlarmTime.snooze(AlarmTime.disable(alarm), now)
        assertTrue(s.enabled && s.snoozed)
        assertEquals(now + 600_000, s.due)
        assertEquals("a restart keeps it", s, AlarmTime.check(s, now + 1_000, la).alarm)
        assertEquals("a clock set back does not make it long", now - 3_600_000 + 600_000, AlarmTime.check(s, now - 3_600_000, la).alarm.due)
    }

    @Test fun `a phone switched on late`() {
        val set = AlarmTime.enable(alarm, at(26, 22), la)
        assertEquals(Check.Wait(set), AlarmTime.check(set, at(27, 7, 29), la))
        assertEquals(Check.RingNow(set), AlarmTime.check(set, at(27, 7, 39), la))
        val missed = AlarmTime.check(set, at(27, 7, 41), la) as Check.Missed
        assertEquals(at(27, 7, 30), missed.at)
        assertFalse(missed.alarm.enabled)
    }

    @Test fun `another time zone moves it to the time of the wall clock there`() {
        val set = AlarmTime.enable(alarm, at(26, 22), la)
        val osh = TimeZone.getTimeZone("Asia/Bishkek")
        assertEquals(at(28, 7, 30, zone = osh), AlarmTime.check(set, at(26, 23), osh).alarm.due)
    }

    @Test fun `it is kept whole, also the parts that are as usual`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val all = Alarm("x", 6, 5, setOf(1, 7), "power", "Power 106", listOf("https://a"), Alarm.Tune.PHONE, Alarm.Instead.TUNE, gently = false, enabled = true, due = 5L, snoozed = true)
        for (a in listOf(all, Alarm())) assertEquals(a, json.decodeFromString(Alarm.serializer(), json.encodeToString(Alarm.serializer(), a)))
        assertEquals(Alarm(hour = 9), json.decodeFromString(Alarm.serializer(), """{"hour":9,"later":1}"""))
    }

    @Test fun `one that is off or was never set`() {
        assertEquals(Check.Wait(alarm), AlarmTime.check(alarm, 0, la))
        assertEquals(at(27, 7, 30), AlarmTime.check(alarm.copy(enabled = true), at(26, 22), la).alarm.due)
    }
}
