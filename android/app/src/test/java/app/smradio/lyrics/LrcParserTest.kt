package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synced lyrics in the LRC format, as LRCLIB returns them. */
class LrcParserTest {
    @Test fun `a time stamp and its line`() =
        assertEquals(listOf(LrcLine(12_340, "Hello")), LrcParser.parse("[00:12.34]Hello"))

    @Test fun `tenths, hundredths, thousandths and whole seconds`() =
        assertEquals(
            listOf(5_000L, 62_500L, 63_120L, 64_123L),
            LrcParser.parse("[00:05]a\n[01:02.5]b\n[01:03.12]c\n[01:04.123]d").map { it.timeMs },
        )

    @Test fun `a line with several stamps appears at each of them`() =
        assertEquals(
            listOf(LrcLine(10_000, "Chorus"), LrcLine(30_000, "Chorus")),
            LrcParser.parse("[00:10.00][00:30.00]Chorus"),
        )

    @Test fun `tags without times are skipped`() =
        assertEquals(listOf(LrcLine(1_000, "x")), LrcParser.parse("[ar:Rihanna]\n[ti:Umbrella]\n[length:04:35]\n[00:01.00]x"))

    // LRC: a positive offset shows the lyrics earlier
    @Test fun `the offset tag shifts every line`() =
        assertEquals(listOf(LrcLine(1_500, "x")), LrcParser.parse("[offset:+500]\n[00:02.00]x"))

    @Test fun `lines come out in time order`() =
        assertEquals(listOf(1_000L, 2_000L, 3_000L), LrcParser.parse("[00:03.00]c\n[00:01.00]a\n[00:02.00]b").map { it.timeMs })

    @Test fun `an empty line (an instrumental break) is kept`() =
        assertEquals(listOf(LrcLine(15_000, "")), LrcParser.parse("[00:15.00]"))

    @Test fun `text is trimmed and windows line ends are fine`() =
        assertEquals(listOf(LrcLine(1_000, "Ella ella"), LrcLine(2_000, "eh eh")), LrcParser.parse("[00:01.00] Ella ella \r\n[00:02.00]eh eh\r\n"))

    @Test fun `plain text without stamps gives nothing`() =
        assertTrue(LrcParser.parse("just words\nmore words").isEmpty())
}
