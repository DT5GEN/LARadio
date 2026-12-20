package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

/** The lit line goes forward with the song and does not flicker back when the position trembles. */
class LineTrackerTest {
    private val lines = listOf(LrcLine(1_000, "a"), LrcLine(5_000, "b"), LrcLine(6_000, "c"), LrcLine(20_000, "d"))
    private val tracker = LineTracker()

    @Test fun `it goes forward as the song does`() =
        assertEquals(listOf(-1, 0, 1, 2, 3), listOf(0L, 1_000L, 5_000L, 6_500L, 20_000L).map { tracker.at(lines, it) })

    @Test fun `a small step back keeps the line`() {
        tracker.at(lines, 20_050)
        assertEquals(3, tracker.at(lines, 19_900))
        assertEquals(3, tracker.at(lines, 18_500))
        assertEquals(3, tracker.at(lines, 20_100))
    }

    @Test fun `a big step back is a seek`() {
        tracker.at(lines, 20_050)
        assertEquals(2, tracker.at(lines, 18_400))
    }

    @Test fun `small steps back do not add up to a wrong line`() {
        tracker.at(lines, 20_050)
        assertEquals(3, tracker.at(lines, 19_000))
        assertEquals(2, tracker.at(lines, 18_000))
    }

    @Test fun `the listener's own shift is followed at once`() {
        tracker.at(lines, 6_100, timing = 0L)
        assertEquals(1, tracker.at(lines, 5_600, timing = -500L))
        // and it stays there, the shift being the same
        assertEquals(1, tracker.at(lines, 5_700, timing = -500L))
    }

    @Test fun `another text starts anew`() {
        tracker.at(lines, 20_050)
        assertEquals(0, tracker.at(listOf(LrcLine(0, "x"), LrcLine(20_000, "y")), 19_500))
    }

    @Test fun `an unknown position lights nothing and forgets the line`() {
        tracker.at(lines, 20_050)
        assertEquals(-1, tracker.at(lines, null))
        assertEquals(2, tracker.at(lines, 19_900))
    }
}
