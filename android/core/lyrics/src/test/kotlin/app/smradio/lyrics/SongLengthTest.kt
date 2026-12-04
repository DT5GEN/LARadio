package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * How long a song is, from its lyrics (D-136): a song recording whose station sends no new title must still stop
 * near the song's end (04.12 02:10: "Say My Name" and two more songs ended up in one file).
 */
class SongLengthTest {
    @Test fun `the database length when there is one`() =
        assertEquals(275_000L, Lyrics(emptyList(), "x", false, durationSec = 275).songLengthMs())

    @Test fun `otherwise the last sung line and a short outro`() =
        assertEquals(200_000L + 30_000L, Lyrics(listOf(LrcLine(10_000, "a"), LrcLine(200_000, "b")), null, false).songLengthMs())

    @Test fun `plain text alone does not tell the length`() =
        assertNull(Lyrics(emptyList(), "just words", false).songLengthMs())
}
