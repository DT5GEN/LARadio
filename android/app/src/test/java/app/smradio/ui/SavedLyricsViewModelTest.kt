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
