package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Test

/** The search in the recordings: by the artist and the title at once, as the user types. */
class RecSearchTest {
    private class Rec(val id: Int, val artist: String?, val title: String)

    private val recs = listOf(
        Rec(1, "Бутырка", "Мы расстаёмся"),
        Rec(2, "No Doubt", "Don't Speak"),
        Rec(3, "KAZKA", "Нічна"),
        Rec(4, null, "Гости из будущего - Он чужой"),
        Rec(5, "Scooter", "How Much Is The Fish"),
    )

    private fun find(query: String) = RecSearch.filter(recs, query) { listOf(it.artist, it.title) }.map { it.id }

    @Test fun `the artist and the title are searched together, the words in any order`() {
        assertEquals(listOf(2), find("speak doubt"))
        assertEquals(listOf(2), find("no don"))
        assertEquals(listOf(1), find("расст бутыр"))
    }

    @Test fun `every word must be there`() = assertEquals(emptyList<Int>(), find("doubt fish"))

    @Test fun `the case does not matter`() {
        assertEquals(listOf(3), find("kazka нІЧНА"))
        assertEquals(listOf(5), find("SCOOTER"))
    }

    @Test fun `ё and е are one letter in the query and in the name`() {
        assertEquals(listOf(1), find("расстаемся"))
        assertEquals(listOf(1), find("расстаёмся"))
        assertEquals(listOf(4), find("будущёго"))
    }

    @Test fun `the beginning and the middle of a word are found`() {
        assertEquals(listOf(5), find("sco"))
        assertEquals(listOf(5), find("oot"))
    }

    @Test fun `one apostrophe is as good as another`() = assertEquals(listOf(2), find("don’t"))

    @Test fun `an empty query shows everything in the same order`() {
        assertEquals(listOf(1, 2, 3, 4, 5), find(""))
        assertEquals(listOf(1, 2, 3, 4, 5), find("  "))
    }

    @Test fun `extra spaces do not matter`() = assertEquals(listOf(2), find("  doubt   speak "))

    private val words = mapOf(3 to "Нічна дорога не спить", 5 to "I want you back for the rhythm", 2 to "you and me").mapValues { RecSearch.plain(it.value) }
    private fun findText(query: String) = RecSearch.filter(recs, query, { words[it.id] }) { listOf(it.artist, it.title) }.map { it.id }

    @Test fun `a song is found by its words, a name comes before a text`() {
        assertEquals(listOf(3), findText("Дорога"))
        assertEquals(listOf(3), findText("kazka спить"))
        assertEquals("2 is only in the text of 5", listOf(1, 3), RecSearch.filter(recs, "ночь", { if (it.id == 1) null else words[it.id]?.plus(" ночь").takeIf { _ -> it.id == 3 } }) { listOf(it.artist, if (it.id == 1) "ночь" else it.title) }.map { it.id })
    }

    @Test fun `the words are looked through from three letters on`() {
        assertEquals(emptyList<Int>(), findText("yo"))
        assertEquals(listOf(2, 5), findText("you"))
    }

    @Test fun `more fields can take part, such as the words of the song`() {
        val words = mapOf(3 to "Нічна дорога кличе")
        assertEquals(listOf(3), RecSearch.filter(recs, "kazka дорога") { listOf(it.artist, it.title, words[it.id]) }.map { it.id })
    }
}
