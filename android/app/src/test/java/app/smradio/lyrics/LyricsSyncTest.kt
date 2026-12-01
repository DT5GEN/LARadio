package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which line is sung at a position in the song. */
class LyricsSyncTest {
    private val lines = listOf(LrcLine(1_000, "a"), LrcLine(5_000, "b"), LrcLine(9_000, "c"))

    @Test fun `before the first line nothing is highlighted`() = assertEquals(-1, LyricsSync.indexAt(lines, 500))

    @Test fun `a line is current from its stamp`() = assertEquals(1, LyricsSync.indexAt(lines, 5_000))

    @Test fun `and stays current until the next one`() = assertEquals(1, LyricsSync.indexAt(lines, 8_999))

    @Test fun `the last line stays current to the end`() = assertEquals(2, LyricsSync.indexAt(lines, 600_000))

    @Test fun `no lines, no index`() = assertEquals(-1, LyricsSync.indexAt(emptyList(), 1_000))

    @Test fun `lines with the same time pick the last of them`() =
        assertEquals(1, LyricsSync.indexAt(listOf(LrcLine(1_000, "a"), LrcLine(1_000, "b"), LrcLine(4_000, "c")), 2_000))
}
