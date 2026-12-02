package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Paragraphs of a song: what one tap translates (and later plays). */
class ParagraphsTest {
    private fun timed(vararg l: Pair<Long, String>) = l.map { LrcLine(it.first, it.second) }
    private fun plain(vararg l: String) = l.map { LrcLine(0, it) }

    @Test fun `a blank line separates paragraphs and belongs to none`() =
        assertEquals(listOf(listOf(0, 1), listOf(3)), Paragraphs.of(plain("a", "b", "", "c"), timed = false))

    @Test fun `a long pause between sung lines starts a new paragraph`() =
        assertEquals(
            listOf(listOf(0, 1), listOf(2, 3)),
            Paragraphs.of(timed(1_000L to "a", 3_000L to "b", 12_000L to "c", 14_000L to "d"), timed = true),
        )

    @Test fun `without times the pauses do not count`() =
        assertEquals(listOf(listOf(0, 1, 2)), Paragraphs.of(plain("a", "b", "c"), timed = false))

    @Test fun `a very long run is cut into parts of four lines`() =
        assertEquals(
            listOf(listOf(0, 1, 2, 3), listOf(4, 5, 6, 7), listOf(8, 9)),
            Paragraphs.of(plain("1", "2", "3", "4", "5", "6", "7", "8", "9", "10"), timed = false),
        )

    @Test fun `blank lines only give no paragraphs`() = assertTrue(Paragraphs.of(plain("", " "), timed = false).isEmpty())

    @Test fun `the text of a paragraph is its lines`() =
        assertEquals("a\nb", Paragraphs.text(plain("a", "b", "", "c"), listOf(0, 1)))

    @Test fun `a translation with the same number of lines replaces line by line`() =
        assertEquals(mapOf(4 to "Один", 5 to "Два"), Paragraphs.spread(listOf(4, 5), "Один\nДва"))

    @Test fun `a translation with other lines goes whole to the first line`() =
        assertEquals(mapOf(4 to "Один два три", 5 to ""), Paragraphs.spread(listOf(4, 5), "Один два три"))
}
