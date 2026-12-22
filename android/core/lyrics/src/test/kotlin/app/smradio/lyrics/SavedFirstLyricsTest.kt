package app.smradio.lyrics

import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** The text of the song that plays comes from the saved ones first (D-174: 67 saved texts were not shown without a network). */
class SavedFirstLyricsTest {
    private val library = object : SavedLyricsLibrary {
        override val items = MutableStateFlow<List<SavedLyrics>>(emptyList())
        override fun save(item: SavedLyrics) { items.value += item }
        override fun remove(key: String) = Unit
    }
    private val online = object : LyricsRepository {
        var asked = 0
        var answer: Lyrics? = null
        var fail = false
        override suspend fun find(song: Song): Lyrics? { asked++; if (fail) throw IOException("failed to connect to lrclib.net"); return answer }
    }
    private val lyrics = SavedFirstLyrics(library, online)

    private fun text(t: String) = Lyrics(listOf(LrcLine(1_000, t)), plain = null, instrumental = false)
    private fun save(artist: String, title: String, t: String, at: Long = 1) = library.save(SavedLyrics.of(Song(artist, title), text(t), at))
    private fun find(artist: String, title: String) = runBlocking { lyrics.find(Song(artist, title, 169)) }?.lines?.single()?.text

    @Test fun `a saved text opens without a network`() {
        save("Руки Вверх!", "Думала", "Я думала")
        online.fail = true
        assertEquals("Я думала", find("Руки Вверх!", "Думала"))
        assertEquals("the network is not asked at all", 0, online.asked)
    }

    @Test fun `the station writes the artists in its own way`() {
        save("MACAN/БАСТА", "Пусть Бог будет рядом", "текст")
        online.fail = true
        for (a in listOf("MACAN, Баста", "macan & баста", "MACAN feat. Баста", "Macan ft Баста")) assertEquals(a, "текст", find(a, "Пусть Бог Будет  Рядом (Radio Edit)"))
        save("T-Fest feat Баста", "Ещё", "е и ё")
        assertEquals("е и ё", find("T-Fest", "Еще"))
    }

    @Test fun `the exact name wins over another spelling`() {
        save("Blackstreet", "No Diggity", "one")
        save("BLACKSTREET / DR. DRE", "No Diggity", "two", at = 9)
        assertEquals("one", find("blackstreet", "No Diggity"))
        assertEquals("two", find("Blackstreet & Dr. Dre", "No Diggity"))
    }

    @Test fun `what is not saved is asked online`() {
        save("Rihanna", "Umbrella", "Ella")
        online.answer = text("Diamonds")
        assertEquals("Diamonds", find("Rihanna", "Diamonds"))
    }

    @Test fun `a saved remix helps only when there is nothing better`() {
        save("Ice Cube", "Check Yo Self (Remix)", "saved")
        online.answer = text("online")
        assertEquals("online", find("Ice Cube / Das Efx", "Check Yo Self"))
        online.answer = null
        assertEquals("saved", find("Ice Cube / Das Efx", "Check Yo Self"))
        online.fail = true
        assertEquals("saved", find("Ice Cube / Das Efx", "Check Yo Self"))
    }

    private fun auto(title: String, t: String, sec: Int) =
        library.save(SavedLyrics.of(Song("KAZKA", title, sec), text(t), 1).copy(auto = true))

    @Test fun `the text of a recording opens at once for that recording`() {
        auto("Нічна", "запись", sec = 171)
        online.fail = true
        assertEquals("запись", find("KAZKA", "Нічна"))
        assertEquals(0, online.asked)
    }

    @Test fun `the text of a recording from the middle, found without a length, opens at once too`() {
        library.save(SavedLyrics.of(Song("KAZKA", "Нічна"), text("запись"), 1).copy(auto = true))
        online.fail = true
        assertEquals("запись", runBlocking { lyrics.find(Song("KAZKA", "Нічна")) }!!.lines.single().text)
        assertEquals(0, online.asked)
    }

    @Test fun `for the radio and for another length the base answers as before, the kept text helps when it cannot`() {
        auto("Нічна", "запись", sec = 60)
        online.answer = text("база")
        assertEquals("база", find("KAZKA", "Нічна"))
        assertEquals("база", runBlocking { lyrics.find(Song("KAZKA", "Нічна")) }!!.lines.single().text)
        online.answer = null
        assertEquals("запись", find("KAZKA", "Нічна"))
        online.fail = true
        assertEquals("запись", find("KAZKA", "Нічна"))
    }

    @Test fun `what a song shows is known without a request`() {
        online.answer = text("база")
        assertEquals(null, runBlocking { lyrics.known(Song("KAZKA", "Нічна", 171)) })
        auto("Нічна", "запись", sec = 171)
        assertEquals("запись", runBlocking { lyrics.known(Song("KAZKA", "Нічна", 171)) }!!.lines.single().text)
        assertEquals(0, online.asked)
    }

    @Test fun `nothing anywhere - not found, or the failure of the network`() {
        assertNull(find("Nobody", "Nothing"))
        online.fail = true
        assertThrows(IOException::class.java) { find("Nobody", "Nothing") }
    }
}
