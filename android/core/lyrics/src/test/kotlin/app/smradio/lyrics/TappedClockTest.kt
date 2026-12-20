package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

/** The position in the song counted from a tap on the sung line, when the radio does not give one. */
class TappedClockTest {
    private val tapped = TappedClock(lineMs = 30_000, atMs = 1_000)

    @Test fun `it runs from the tapped line`() = assertEquals(32_500L, tapped.at(3_500))

    @Test fun `a moment read before the tap does not light the line above`() = assertEquals(30_000L, tapped.at(850))

    @Test fun `the timing buttons move it`() {
        assertEquals(30_500L, tapped.shifted(500).at(1_000))
        assertEquals(25_500L, tapped.shifted(500).shifted(-5_000).at(1_000))
        assertEquals(-4_500L, tapped.shifted(500).shifted(-5_000).shiftMs)
    }
}
