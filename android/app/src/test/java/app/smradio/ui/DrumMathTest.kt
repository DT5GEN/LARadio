package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The counter drums of the start-time picker: where a row is, how it looks, which time it gives (D-152). */
class DrumMathTest {
    @Test fun `the row in the window is full size and bright`() {
        val look = DrumMath.look(0f)
        assertEquals(1f, look.scale, 0f)
        assertEquals(1f, look.alpha, 0f)
        assertEquals(0f, look.rotationX, 0f)
    }

    @Test fun `the neighbours are smaller, dimmer and tilted opposite ways`() {
        val above = DrumMath.look(-1f)
        val below = DrumMath.look(1f)
        assertTrue(above.scale < 1f && above.alpha < 1f && above.alpha > 0.3f)
        assertTrue(above.rotationX > 0f && below.rotationX < 0f)
    }

    @Test fun `two rows away a number is out of sight`() = assertEquals(0f, DrumMath.look(2f).alpha, 0.11f)

    @Test fun `the row in the middle follows the scroll`() {
        assertEquals(12, DrumMath.centeredRow(firstIndex = 10, firstOffsetPx = 30, rowPx = 100))
        assertEquals(13, DrumMath.centeredRow(firstIndex = 10, firstOffsetPx = 50, rowPx = 100))
    }

    @Test fun `hours go round`() {
        assertEquals(23, DrumMath.valueOf(-1, 24, wraps = true))
        val first = DrumMath.firstFor(9, 24, wraps = true)
        assertEquals(9, DrumMath.valueOf(DrumMath.centeredRow(first, 0, 100), 24, wraps = true))
        assertTrue(first > 24 * 100 && first < DrumMath.rows(24, wraps = true) - 24 * 100)
    }

    @Test fun `days do not go round and start at today`() {
        val first = DrumMath.firstFor(0, 60, wraps = false)
        assertEquals(0, DrumMath.valueOf(DrumMath.centeredRow(first, 0, 100), 60, wraps = false))
        assertEquals(59, DrumMath.valueOf(DrumMath.centeredRow(DrumMath.firstFor(59, 60, false), 0, 100), 60, wraps = false))
        assertEquals(64, DrumMath.rows(60, wraps = false))
    }

    private val bishkek = TimeZone.getTimeZone("Asia/Bishkek")

    @Test fun `day, hour and minute make the start`() {
        val day = StartTime.dayOf(1796535000000L, bishkek)
        val c = Calendar.getInstance(bishkek).apply { timeInMillis = StartTime.combine(day, 9, 30, bishkek) }
        assertEquals(9, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, c.get(Calendar.MINUTE))
        assertEquals(0, c.get(Calendar.SECOND))
    }

    @Test fun `the day list starts at midnight today and goes day by day`() {
        val days = StartTime.days(1796535000000L, 3, bishkek)
        assertEquals(StartTime.dayOf(1796535000000L, bishkek), days[0])
        assertEquals(24 * 3600_000L, days[1] - days[0])
        assertEquals(24 * 3600_000L, days[2] - days[1])
    }

    @Test fun `the clock change day still gives the chosen hour`() {
        val la = TimeZone.getTimeZone("America/Los_Angeles")
        val c = Calendar.getInstance(la).apply { set(2027, Calendar.MARCH, 14, 12, 0) }
        val start = StartTime.combine(StartTime.dayOf(c.timeInMillis, la), 9, 0, la)
        assertEquals(9, Calendar.getInstance(la).apply { timeInMillis = start }.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun `a click for every row a finger turns, none for the first look and for what the app turns`() {
        val t = DrumTicks()
        assertFalse("opened", t.pass(100, byFinger = false, now = 0))
        assertEquals(20, (1..20).count { t.pass(100 + it, byFinger = true, now = it * 40L) })
        assertEquals(0, (1..20).count { t.pass(120 - it, byFinger = false, now = 1_000 + it * 40L) })
        assertFalse("the same row", t.pass(100, byFinger = true, now = 5_000))
    }

    @Test fun `a fast drum clicks once in 30 ms at the most`() {
        val t = DrumTicks()
        t.pass(0, byFinger = false, now = 0)
        val at = (1..100).map { it * 8L }.filter { t.pass((it / 8).toInt() * 3, byFinger = true, now = it) }
        assertTrue("$at", at.zipWithNext().all { (a, b) -> b - a >= 30 })
        assertTrue("it goes on clicking: ${at.size}", at.size >= 20)
    }
}
