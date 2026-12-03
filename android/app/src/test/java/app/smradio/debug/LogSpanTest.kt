package app.smradio.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "Everything" in the log export says what it covers: from which line to which, how many. */
class LogSpanTest {
    @Test fun `first and last time of the lines`() {
        val s = LogSpan.of(listOf("garbage", "07:43:17.074 W Lyrics: x", "08:02:28.021 I Player: y", "09:38:12.068 I Player: z"))!!
        assertEquals("07:43:17", s.from)
        assertEquals("09:38:12", s.to)
        assertEquals(4, s.lines)
    }

    @Test fun `no timed lines, no span`() = assertNull(LogSpan.of(listOf("a", "b")))
}
