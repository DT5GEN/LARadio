package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipRangeTest {
    @Test fun `half a minute from a third of the song`() {
        assertEquals(ClipRange(80_000, 30_000), ClipRange.first(240_000))
        assertEquals(110_000, ClipRange.first(240_000).endMs)
    }

    @Test fun `the piece is always whole and inside the song`() {
        assertEquals(ClipRange(180_000, 60_000), ClipRange.at(240_000, 60, 239_000))
        assertEquals(ClipRange(0, 15_000), ClipRange.at(240_000, 15, -5))
        assertEquals("a third would leave too little", ClipRange(10_000, 30_000), ClipRange.first(40_000))
    }

    @Test fun `a song shorter than the piece goes entire`() {
        assertEquals(ClipRange(0, 20_000), ClipRange.at(20_000, 30, 12_000))
        assertEquals(ClipRange(0, 0), ClipRange.first(0))
    }

    private val lines = listOf(10_000L to "one", 20_000L to "two", 30_000L to "three")

    @Test fun `the line that is sung at the beginning`() {
        assertEquals("two", ClipRange.lineAt(ClipRange(22_000, 15_000), lines))
        assertEquals("before the first words the first of them", "one", ClipRange.lineAt(ClipRange(0, 15_000), lines))
        assertEquals("the old line is over in a moment", "three", ClipRange.lineAt(ClipRange(29_600, 15_000), lines))
        assertEquals("three", ClipRange.lineAt(ClipRange(60_000, 15_000), lines))
        assertNull(ClipRange.lineAt(ClipRange(0, 5_000), lines))
        assertNull(ClipRange.lineAt(ClipRange(0, 5_000), emptyList<Pair<Long, String>>()))
    }

    @Test fun `from line to line, a moment before the words`() {
        fun to(start: Long, forward: Boolean) = ClipRange.toLine(ClipRange(start, 15_000), 60_000, lines, forward)
        assertEquals(9_800L, to(0, true))
        assertEquals(19_800L, to(9_800, true))
        assertEquals("the beginning of the line that is sung", 19_800L, to(24_000, false))
        assertEquals(9_800L, to(19_800, false))
        assertNull(to(9_800, false))
        assertNull(to(29_800, true))
        assertNull("no room for the piece after it", ClipRange.toLine(ClipRange(19_800, 15_000), 40_000, lines, true))
        assertEquals("the words it was put before", "two", ClipRange.lineAt(ClipRange(19_800, 15_000), lines))
        assertEquals("a short line before does not matter", "two", ClipRange.lineAt(ClipRange(19_800, 15_000), listOf(19_500L to "hey", 20_000L to "two")))
    }

    @Test fun `a recording from the middle of a song looks further in the text`() {
        assertEquals("three", ClipRange.lineAt(ClipRange(1_000, 15_000), lines, shiftMs = 30_000))
    }
}
