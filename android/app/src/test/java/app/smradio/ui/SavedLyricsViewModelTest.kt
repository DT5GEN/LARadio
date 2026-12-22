package app.smradio.ui

import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsHit
import app.smradio.lyrics.LyricsSearch
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.SavedLyricsLibrary
import app.smradio.lyrics.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** "Saved lyrics": the star on the lyrics page, the saved list and the search in the whole database. */
@OptIn(ExperimentalCoroutinesApi::class)
class SavedLyricsViewModelTest {
    private class FakeLibrary : SavedLyricsLibrary {
        override val items = MutableStateFlow<List<SavedLyrics>>(emptyList())
        override fun save(item: SavedLyrics) { items.value = items.value.filter { it.key != item.key } + item }
        override fun remove(key: String) { items.value = items.value.filter { it.key != key } }
    }

    private class FakeSearch : LyricsSearch {
        val asked = mutableListOf<String>()
        var fail = false
        override suspend fun search(query: String): List<LyricsHit> {
            asked += query
            if (fail) throw java.io.IOException("timeout")
            return listOf(LyricsHit(Song("T.I.", "Live Your Life", 338), "Paper Trail", Lyrics(emptyList(), "My life", false)))
        }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val library = FakeLibrary()
    private val searcher = FakeSearch()
    private lateinit var vm: SavedLyricsViewModel
    private val umbrella = Song("Rihanna", "Umbrella")
    private val text = Lyrics(listOf(LrcLine(1_000, "Ella ella")), "Ella ella", false)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = SavedLyricsViewModel(library, searcher, io = dispatcher, clock = { 42 })
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `the star saves the song and a second tap removes it`() {
        vm.toggleSave(umbrella, text)
        assertTrue(vm.isSaved(umbrella, library.items.value))
        assertEquals(42L, library.items.value.single().savedAt)
        vm.toggleSave(umbrella, text)
        assertFalse(vm.isSaved(umbrella, library.items.value))
    }

    @Test fun `the star makes the text of a recording own, without the star it is of the recording again`() {
        val rec = app.smradio.lyrics.RecordedSong("r1", umbrella.copy(durationSec = 270), 1, false)
        vm = SavedLyricsViewModel(library, searcher, io = dispatcher, clock = { 42 }, recordings = { listOf(rec) })
        library.save(SavedLyrics.of(rec.song, text, 1).copy(auto = true))
        assertFalse(vm.isSaved(umbrella, library.items.value))
        vm.toggleSave(umbrella, Lyrics(emptyList(), "another version", false))
        assertTrue(vm.isSaved(umbrella, library.items.value))
        assertEquals("the text the recording is timed by stays", text.lines, library.items.value.single().lyrics.lines)
        vm.toggleSave(umbrella, text)
        val back = library.items.value.single()
        assertEquals(true to 270, back.auto to back.durationSec)
    }

    // the recording is written with a guest, the database knows the song without one
    private val recorded = app.smradio.lyrics.RecordedSong("r1", Song("Rihanna & Jay-Z", "Umbrella", 270), 1, false)
    private val right = Lyrics(listOf(LrcLine(9_000, "right")), null, false)
    private val shown = app.smradio.lyrics.SavedFirstLyrics(library, object : app.smradio.lyrics.LyricsRepository {
        override suspend fun find(song: Song) = text
    })

    private fun withWrongText() {
        vm = SavedLyricsViewModel(library, searcher, io = dispatcher, clock = { 42 }, recordings = { listOf(recorded) }, texts = shown)
        library.save(SavedLyrics.of(recorded.song, text, 1).copy(auto = true))
    }

    @Test fun `a text chosen in the search takes the place of a wrong one, the recording shows it`() = kotlinx.coroutines.runBlocking {
        withWrongText()
        vm.choose(umbrella, right)
        val only = library.items.value.single()
        assertEquals(false to right.lines, only.auto to only.lyrics.lines)
        assertEquals(right.lines, shown.find(recorded.song)!!.lines)
        val change = vm.chosen.first()
        assertEquals(listOf(umbrella, right, setOf("r1")), listOf(change.song, change.lyrics, change.retimed))
        // the star taken off: the chosen text stays with the recording, the wrong one does not come back
        vm.choose(umbrella, right)
        assertEquals(true to right.lines, library.items.value.single().let { it.auto to it.lyrics.lines })
        assertEquals(right.lines, shown.find(recorded.song)!!.lines)
    }

    @Test fun `opened from the search, the star keeps what is read and the shift found while reading it`() = kotlinx.coroutines.runBlocking {
        withWrongText()
        vm.open(LyricsHit(umbrella, null, right))
        vm.placed("r1")
        vm.toggleOpened()
        assertEquals(right.lines, library.items.value.single().lyrics.lines)
        assertEquals(emptySet<String>(), vm.chosen.first().retimed)
    }

    @Test fun `opened from the list, the star keeps the text of the recording word for word`() {
        withWrongText()
        vm.open(library.items.value.single())
        vm.toggleOpened()
        assertEquals(false to text.lines, library.items.value.single().let { it.auto to it.lyrics.lines })
    }

    @Test fun `a search in the database shows its results`() {
        vm.search("t.i. live your life")
        assertEquals(listOf("t.i. live your life"), searcher.asked)
        assertEquals("Live Your Life", vm.results.value.hits.single().song.title)
        assertFalse(vm.results.value.loading)
    }

    @Test fun `a too short query is not sent`() {
        vm.search(" a ")
        assertTrue(searcher.asked.isEmpty())
        assertTrue(vm.results.value.hits.isEmpty())
    }

    @Test fun `a failed search says so`() {
        searcher.fail = true
        vm.search("umbrella")
        assertNotNull(vm.results.value.error)
        assertFalse(vm.results.value.loading)
    }

    @Test fun `a result or a saved song opens in the reader`() {
        vm.search("live your life")
        vm.open(vm.results.value.hits.single())
        assertEquals("Live Your Life", vm.opened.value!!.song.title)
        vm.toggleSave(umbrella, text)
        vm.open(library.items.value.single())
        assertEquals(umbrella.title, vm.opened.value!!.song.title)
    }
}
