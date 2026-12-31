package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SungLinesTest {
    private val song = listOf(10_000L to "one", 13_000L to "two", 16_000L to "three", 19_000L to "", 30_000L to "four", 33_000L to " ", 36_000L to "five")

    /** the sung line and those after it; "-": nothing */
    private fun SungLines.told(ms: Long): String {
        val seen = at(ms)
        assertTrue("$ms: still changing", seen.size < 2 && seen.all { it.shown == 1f })
        return seen.firstOrNull()?.card?.let { c -> listOf(c.sung ?: "…").plus(c.next).joinToString(" / ") } ?: "-"
    }

    @Test fun `the line that is sung and the two after it`() {
        val s = SungLines(song)
        assertEquals("one / two / three", s.told(10_000))
        assertEquals("one / two / three", s.told(12_700))
        assertEquals("two / three", s.told(13_000))
    }

    @Test fun `in a long break there are no words, the next ones come two seconds before they are sung`() {
        val s = SungLines(song)
        assertEquals("the line after the break does not wait on the screen", "three", s.told(16_500))
        assertEquals("-", s.told(19_000))
        assertEquals("-", s.told(27_800))
        assertEquals("… / four / five", s.told(28_000))
        assertEquals("four / five", s.told(30_000))
    }

    @Test fun `an empty line puts the words out, in a short break the next line stays`() {
        val s = SungLines(song)
        assertEquals("… / five", s.told(33_000))
        assertEquals("… / five", s.told(35_800))
        assertEquals("five", s.told(36_000))
    }

    @Test fun `a line without an end does not stay through a break`() {
        val s = SungLines(listOf(0L to "a", 30_000L to "b"))
        assertEquals("a", s.told(6_000))
        assertEquals("-", s.told(8_000))
        assertEquals("… / b", s.told(28_500))
        assertEquals("b", s.told(36_000))
        assertEquals("after the last one too", "-", s.told(38_000))
        assertEquals("a slow line is sung as long as it takes", "a / b", SungLines(listOf(0L to "a", 11_000L to "b")).told(10_500))
    }

    @Test fun `a piece from the middle of a line shows it at once`() {
        val s = SungLines(song, startMs = 14_500, lengthMs = 10_000)
        assertEquals("two / three", s.told(0))
        assertEquals("before the first sound as well", "two / three", s.told(-900))
        assertEquals("three", s.told(1_500))
    }

    @Test fun `a second before the song its first line is there`() {
        assertEquals("… / one / two", SungLines(song, startMs = 9_800).told(-850))
        assertEquals("… / one / two", SungLines(song, startMs = 10_000).told(-850))
        assertEquals("one / two / three", SungLines(song, startMs = 10_000).told(0))
        assertEquals("nothing is sung yet", "-", SungLines(song, startMs = 5_000).told(-850))
    }

    @Test fun `the shift of the recording moves every line`() {
        val shifted = SungLines(song.map { it.first - 9_000 to it.second })
        assertEquals("one / two / three", shifted.told(1_000))
        assertEquals("two / three", shifted.told(4_000))
    }

    @Test fun `one line goes softly into the other and is there in time`() {
        val s = SungLines(song)
        val both = s.at(13_000 - SungLines.FADE_MS / 2)
        assertEquals(listOf("one", "two"), both.map { it.card.sung })
        assertEquals(1f, both[0].shown + both[1].shown, 0.001f)
        assertEquals(0.5f, both[1].shown, 0.01f)
        assertEquals("into nothing", 0.5f, s.at(19_000 - SungLines.FADE_MS / 2).single().shown, 0.01f)
        assertTrue(SungLines.FADE_MS in 150..200)
    }

    @Test fun `is anything sung in this piece`() {
        assertTrue(SungLines(song).any)
        assertFalse(SungLines(emptyList()).any)
        assertFalse(SungLines(listOf(5_000L to " ")).any)
        assertFalse("a break", SungLines(song, startMs = 19_500, lengthMs = 8_000).any)
        assertTrue(SungLines(song, startMs = 19_500, lengthMs = 12_000).any)
        assertEquals("one", SungLines(song, startMs = 5_000).sample!!.sung)
    }

    @Test fun `two texts at one moment, the first one counts`() {
        val s = SungLines(listOf(0L to "hola", 0L to "hello", 3_000L to "adiós", 3_000L to "bye"))
        assertEquals("hola / adiós", s.told(0))
        assertEquals("adiós", s.told(3_000))
    }
}
