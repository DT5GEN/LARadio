package app.smradio.lyrics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Do the times of a text fit the recording it is shown with (No Doubt, 21.12: the singing "ended" after the file). */
class LyricsFitTest {
    private fun lines(vararg at: Pair<Long, String>) = at.map { (t, s) -> LrcLine(t, s) }

    private val speak = lines(6_820L to "You and me", 250_920L to "Don't tell 'cause hurts", 252_710L to "")

    @Test fun `singing after the end of the recording means the times are off`() =
        assertTrue(LyricsFit.runsPast(speak, durationMs = 237_000, offsetMs = 0))

    @Test fun `the offset that puts the song in its place fits`() =
        assertFalse(LyricsFit.runsPast(speak, durationMs = 237_000, offsetMs = 12_500))

    @Test fun `the empty line at the end is not singing`() =
        assertFalse(LyricsFit.runsPast(lines(1_000L to "a", 200_000L to ""), durationMs = 100_000, offsetMs = 0))

    @Test fun `a last word cut off by the recording is not a mistake`() =
        assertFalse(LyricsFit.runsPast(speak, durationMs = 250_000, offsetMs = 0))

    @Test fun `nothing is said without a length or without a text`() {
        assertFalse(LyricsFit.runsPast(speak, durationMs = null, offsetMs = 0))
        assertFalse(LyricsFit.runsPast(emptyList(), durationMs = 100_000, offsetMs = 0))
    }
}
