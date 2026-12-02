package app.smradio.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class RecPlanTest {
    /** Local time; 2026-01-05 is a Monday. */
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.JANUARY, day, hour, minute) }.timeInMillis

    private fun plan(start: Long, repeat: String, minutes: Int = 60) =
        RecPlan(id = "p", stationId = "s", stationName = "S", startMs = start, durationMin = minutes, repeat = repeat)

    @Test fun `one-time plan in the future starts at its time`() {
        val p = plan(at(5, 10), Repeat.NONE)
        assertEquals(at(5, 10), p.nextStart(after = at(5, 9)))
    }

    @Test fun `one-time plan that is running is still returned`() {
        val p = plan(at(5, 10), Repeat.NONE)
        assertEquals(at(5, 10), p.nextStart(after = at(5, 10, 30)))
    }

    @Test fun `one-time plan that is over is forgotten`() {
        val p = plan(at(5, 10), Repeat.NONE)
        assertNull(p.nextStart(after = at(5, 11)))
    }

    @Test fun `daily plan repeats on the next day`() {
        val p = plan(at(5, 10), Repeat.DAILY)
        assertEquals(at(6, 10), p.nextStart(after = at(5, 11)))
    }

    @Test fun `daily plan never starts before its first start`() {
        val p = plan(at(5, 10), Repeat.DAILY)
        assertEquals(at(5, 10), p.nextStart(after = at(3, 8)))
    }

    @Test fun `weekday plan skips the weekend`() {
        val friday = plan(at(9, 10), Repeat.WEEKDAYS)
        assertEquals(at(12, 10), friday.nextStart(after = at(9, 11)))
    }

    @Test fun `weekly plan comes back on the same weekday`() {
        val p = plan(at(5, 10), Repeat.WEEKLY)
        assertEquals(at(12, 10), p.nextStart(after = at(5, 11)))
    }

    @Test fun `repeating plan that is running now is returned`() {
        val p = plan(at(5, 10), Repeat.DAILY)
        assertEquals(at(6, 10), p.nextStart(after = at(6, 10, 20)))
    }
}
