package app.smradio.lyrics

import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The text of a recorded song is kept by itself, for good, and never in place of what the listener has chosen. */
class RecordedTextsTest {
    private var now = 100 * DAY
    private val library = FileSavedLyricsLibrary(java.io.File(Files.createTempDirectory("rec").toFile(), "saved.json"))
    private val base = object : LyricsRepository {
        val asked = mutableListOf<Song>()
        val answers = mutableMapOf<String, String>()
        val cache = mutableMapOf<String, String>()
        var fail = false
        override suspend fun known(song: Song) = cache[song.title]?.let(::text)
        override suspend fun find(song: Song): Lyrics? {
            asked += song
            if (fail) throw IOException("no network")
            return answers[song.title]?.let(::text)
        }
    }
    private val tries = object : TextTries {
        val map = mutableMapOf<String, TextTry>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: TextTry) { map[key] = value }
    }
    private val texts = RecordedTexts(library, base, tries) { now }

    private fun text(t: String) = Lyrics(listOf(LrcLine(1_000, t)), null, instrumental = false)
    private fun rec(title: String, sec: Int = 200, at: Long = 0, partial: Boolean = false, artist: String = "KAZKA", id: String = "$title$sec$at") =
        RecordedSong(id, Song(artist, title, sec), at, partial)
    private fun own(title: String, t: String, artist: String = "KAZKA") = library.save(SavedLyrics.of(Song(artist, title), text(t), 5))
    private fun keep(r: RecordedSong) = runBlocking { texts.keep(r) }
    private fun words(title: String) = library.items.value.filter { it.title == title }.map { it.lines.single().text }
    private val wifi = Net(online = true, unmetered = true, visible = true)

    @Test fun `a text found for a recording is kept with its own mark`() {
        base.answers["Нічна"] = "ніч"
        assertEquals(RecordedTexts.Result.SAVED, keep(rec("Нічна")))
        val s = library.items.value.single()
        assertTrue(s.auto)
        assertEquals(200, s.durationSec)
    }

    @Test fun `a text of the listener is neither asked for again nor replaced`() {
        own("Нічна", "моё", artist = "KAZKA / Хтось")
        base.answers["Нічна"] = "ніч"; base.cache["Нічна"] = "ніч"
        assertNull(texts.next(listOf(rec("Нічна")), wifi))
        runBlocking { texts.keepKnown(listOf(rec("Нічна"))) }
        keep(rec("Нічна")) // the star came while the text was on its way
        assertEquals(listOf("моё"), words("Нічна"))
        assertTrue(library.items.value.none { it.auto })
    }

    @Test fun `what the phone already has is kept at once, without the network`() {
        base.cache["Нічна"] = "ніч"
        assertEquals(1, runBlocking { texts.keepKnown(listOf(rec("Нічна"), rec("Інша"))) })
        assertEquals(listOf("ніч"), words("Нічна"))
        assertTrue(base.asked.isEmpty())
    }

    @Test fun `old recordings wait for the screen and Wi-Fi, one of today only for a network`() {
        val old = rec("Стара", at = now - 5 * DAY)
        val new = rec("Нова", at = now - 1_000)
        for (n in listOf(wifi.copy(visible = false), wifi.copy(unmetered = false), Net(false, false, true))) assertNull("$n", texts.next(listOf(old), n))
        assertEquals("Стара", texts.next(listOf(old), wifi)!!.song.title)
        assertEquals("Нова", texts.next(listOf(old, new), Net(online = true, unmetered = false, visible = false))!!.song.title)
        assertNull(texts.next(listOf(new), Net(online = false, unmetered = false, visible = true)))
    }

    @Test fun `a song that is not in the base is asked again later and less and less often`() {
        val r = rec("Нічна", at = now - 5 * DAY)
        for (gap in listOf(1, 7, 30, 30)) {
            assertEquals(RecordedTexts.Result.NOT_FOUND, keep(r))
            now += gap * DAY - 1
            assertNull("before $gap days", texts.next(listOf(r), wifi))
            now += 1
            assertEquals(r, texts.next(listOf(r), wifi))
        }
    }

    @Test fun `a failure of the network stops everything for a while and does not count as an answer`() {
        val r = rec("Нічна", at = now - 5 * DAY)
        base.fail = true
        assertEquals(RecordedTexts.Result.FAILED, keep(r))
        assertTrue(tries.map.isEmpty())
        assertNull(texts.next(listOf(r, rec("Інша")), wifi))
        now += 2 * 60_000
        assertEquals(r, texts.next(listOf(r), wifi))
        keep(r)
        now += 2 * 60_000
        assertNull("longer after the second failure", texts.next(listOf(r), wifi))
        now += 8 * 60_000
        assertEquals(r, texts.next(listOf(r), wifi))
    }

    @Test fun `an instrumental and an empty answer are not kept`() {
        val quiet = object : LyricsRepository { override suspend fun find(song: Song) = Lyrics(emptyList(), " ", true) }
        assertEquals(RecordedTexts.Result.NOT_FOUND, runBlocking { RecordedTexts(library, quiet, tries) { now }.keep(rec("Нічна")) })
        assertTrue(library.items.value.isEmpty())
        assertEquals("a source without a cache knows nothing in advance", 0, runBlocking { RecordedTexts(library, quiet, tries) { now }.keepKnown(listOf(rec("Нічна"))) })
    }

    @Test fun `a recording is deleted - its own text goes, a starred one stays`() {
        base.answers["Нічна"] = "ніч"; base.answers["Інша"] = "інша"
        val a = rec("Нічна"); val b = rec("Інша"); val c = rec("Моя")
        keep(a); keep(b); own("Моя", "моё")
        assertEquals(1, texts.onGone(listOf(a, b, c), listOf(b)))
        assertEquals(setOf("Інша", "Моя"), library.items.value.map { it.title }.toSet())
    }

    @Test fun `the text stays while another recording of the song is there`() {
        base.answers["Нічна"] = "ніч"
        val a = rec("Нічна", 240); val b = rec("Нічна", 40, partial = true)
        keep(a)
        assertEquals(0, texts.onGone(listOf(a, b), listOf(b)))
        assertEquals(1, library.items.value.size)
    }

    @Test fun `of several recordings the whole one gives the text, a better one later replaces it`() {
        val part = rec("Нічна", 90, at = 2, partial = true)
        val whole = rec("Нічна", 240, at = 1)
        assertEquals(whole, texts.next(listOf(part, whole), wifi))
        base.answers["Нічна"] = "коротка"
        keep(part)
        assertEquals("the kept text is of another length", whole, texts.next(listOf(part, whole), wifi))
        base.answers["Нічна"] = "повна"
        keep(whole)
        assertEquals(listOf("повна"), words("Нічна"))
        assertNull(texts.next(listOf(part, whole), wifi))
    }

    @Test fun `a chosen text with other times takes the shift away, with the same times it stays`() {
        val shown = object : LyricsRepository {
            override suspend fun find(song: Song): Lyrics? = error("no requests")
            override suspend fun known(song: Song) = if (song.durationSec == 90) null else text("old")
        }
        val a = rec("Нічна", 200, artist = "KAZKA & Хтось"); val b = rec("Нічна", 90); val c = rec("Інша")
        fun changed(l: Lyrics) = runBlocking { RecordedTexts.retimed(Song("kazka", "нічна"), l, listOf(a, b, c), shown) }
        assertEquals("of b it is not known what was shown", setOf(b.id), changed(text("the same times, a word corrected")))
        assertEquals(setOf(a.id, b.id), changed(Lyrics(listOf(LrcLine(9_000, "x")), null, false)))
    }

    @Test fun `the recording of a song is found under another spelling`() {
        val r = rec("Нічна (Radio Edit)", artist = "KAZKA & Хтось")
        assertEquals(r, RecordedTexts.recordingOf(Song("kazka", "нічна"), listOf(r)))
        assertNull(RecordedTexts.recordingOf(Song("kazka", "плакала"), listOf(r)))
    }

    private companion object { const val DAY = 24 * 3_600_000L }
}
