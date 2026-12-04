package app.smradio.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "In 1 h 20 min" next to a planned recording, so a 01:40 start is not mistaken for 13:40 (D-135). */
class PlanTimeTest {
    private val min = 60_000L

    @Test fun `hours and minutes until the start`() =
        assertEquals(PlanTime.Until(1, 20), PlanTime.until(now = 0, start = 80 * min))

    @Test fun `less than a minute counts as one, so it never says zero`() =
        assertEquals(PlanTime.Until(0, 1), PlanTime.until(now = 0, start = 20_000))

    @Test fun `a start that has come is not counted`() =
        assertNull(PlanTime.until(now = 10 * min, start = 5 * min))

    @Test fun `days are told as hours`() =
        assertEquals(PlanTime.Until(26, 0), PlanTime.until(now = 0, start = 26 * 60 * min))
}
