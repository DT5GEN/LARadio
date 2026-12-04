package app.smradio.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which scheduled recordings run right now, for the screens (D-135): before, only the notification knew. */
class RunningShowsTest {
    @Test fun `a started recording is listed with its end, then its size grows`() {
        val r = RunningShows()
        r.started("p1", "POWER 106", startMs = 0, endMs = 1_800_000)
        r.progress("p1", bytes = 500_000)
        assertEquals(listOf(RunningShow("p1", "POWER 106", 0, 1_800_000, 500_000)), r.running.value)
    }

    @Test fun `a finished recording goes away, the others stay`() {
        val r = RunningShows()
        r.started("p1", "POWER 106", 0, 1)
        r.started("p2", "REAL 92.3", 0, 1)
        r.finished("p1")
        assertEquals(listOf("p2"), r.running.value.map { it.planId })
        r.finished("p2")
        assertTrue(r.running.value.isEmpty())
    }
}
