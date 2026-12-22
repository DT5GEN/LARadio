package app.smradio.ui

import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lyrics screen: finds the text of the song that plays, keeps the user's timing shift per song. */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModelTest {
    private class FakeRepo : LyricsRepository {
        val asked = mutableListOf<Song>()
        var answer: Lyrics? = Lyrics(listOf(LrcLine(1_000, "Ella ella")), plain = "Ella ella", instrumental = false)
        var fail = false
        override suspend fun find(song: Song): Lyrics? {
            asked += song
            if (fail) throw java.io.IOException("timeout")
            return answer
        }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val repo = FakeRepo()
    private lateinit var vm: LyricsViewModel
    private val umbrella = Song("Rihanna", "Umbrella")
    private var clock = 0L

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = LyricsViewModel(repo, io = dispatcher, now = { clock })
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `lyrics of the song are loaded`() {
        vm.load(umbrella)
        val s = vm.state.value
        assertEquals(umbrella, s.song)
        assertFalse(s.loading)
        assertEquals("Ella ella", s.lyrics!!.lines.single().text)
    }

    @Test fun `a text chosen in the search is shown at once for the song that plays, under any spelling`() {
        vm.load(Song("Rihanna & Jay-Z", "Umbrella", 200))
        vm.shift(3_000)
        val chosen = Lyrics(listOf(LrcLine(9_000, "right")), null, false)
        vm.show(Song("KAZKA", "Нічна"), chosen)
        assertEquals("Ella ella", vm.state.value.lyrics!!.lines.single().text)
        vm.show(umbrella, chosen)
        assertEquals(chosen, vm.state.value.lyrics)
        assertEquals("the shift was for the other text", 0L, vm.offsetMs.value)
        vm.load(Song("Rihanna & Jay-Z", "Umbrella", 200))
        assertEquals("not asked for again", 1, repo.asked.size)
    }

    @Test fun `a chosen text with the same times keeps the shift`() {
        vm.load(umbrella)
        vm.shift(3_000)
        vm.show(umbrella, Lyrics(listOf(LrcLine(1_000, "Ella, ella!")), null, false))
        assertEquals(3_000L, vm.offsetMs.value)
    }

    @Test fun `the same song is not asked for twice`() {
        vm.load(umbrella)
        vm.load(umbrella)
        assertEquals(1, repo.asked.size)
    }

    @Test fun `a song without lyrics in the database is reported as not found`() {
        repo.answer = null
        vm.load(umbrella)
        assertTrue(vm.state.value.notFound)
        assertNull(vm.state.value.error)
    }

    @Test fun `a network failure is shown and can be retried`() {
        repo.fail = true
        vm.load(umbrella)
        assertNotNull(vm.state.value.error)
        assertFalse(vm.state.value.loading)
        repo.fail = false
        vm.load(umbrella)
        assertEquals(2, repo.asked.size)
        assertNotNull(vm.state.value.lyrics)
    }

    @Test fun `no song (a jingle, a station without titles) clears the screen`() {
        vm.load(umbrella)
        vm.load(null)
        assertNull(vm.state.value.song)
        assertNull(vm.state.value.lyrics)
    }

    @Test fun `the timing shift moves in steps and resets with the next song`() {
        vm.load(umbrella)
        vm.shift(+1_000)
        vm.shift(+500)
        assertEquals(1_500L, vm.offsetMs.value)
        vm.load(Song("Drake", "Nokia"))
        assertEquals(0L, vm.offsetMs.value)
    }

    // tested on REAL 92.3: the needed shift differs from song to song (1.5 s, 5 s), so nothing is carried over
    @Test fun `every song starts without a shift, also on the same station`() {
        vm.load(umbrella)
        vm.shift(+5_000)
        vm.load(Song("Drake", "Nokia"))
        assertEquals(0L, vm.offsetMs.value)
    }

    @Test fun `tapping the line that is sung sets the shift exactly`() {
        vm.load(umbrella)
        vm.setOffset(12_345)
        assertEquals(12_345L, vm.offsetMs.value)
    }

    // D-129: the look-ahead loop asks every second; a song whose lookup fails (a timeout through every proxy, a
    // station's name taken for a song) was asked again every ~13 s all evening.

    @Test fun `looking ahead does not hammer a song whose lookup fails`() {
        repo.fail = true
        vm.loadAhead(umbrella)
        clock = 10_000; vm.loadAhead(umbrella)
        assertEquals(1, repo.asked.size)
        clock = 31_000; vm.loadAhead(umbrella)
        assertEquals(2, repo.asked.size)
        // the next wait is longer: 2 minutes
        clock = 31_000 + 60_000; vm.loadAhead(umbrella)
        assertEquals(2, repo.asked.size)
        clock = 31_000 + 121_000; vm.loadAhead(umbrella)
        assertEquals(3, repo.asked.size)
    }

    @Test fun `opening the lyrics asks again at once, even after a failure`() {
        repo.fail = true
        vm.loadAhead(umbrella)
        vm.load(umbrella)
        assertEquals(2, repo.asked.size)
    }

    @Test fun `a new song is looked up at once`() {
        repo.fail = true
        vm.loadAhead(umbrella)
        vm.loadAhead(Song("Drake", "Nokia"))
        assertEquals(2, repo.asked.size)
    }
    private class MemoryHints : HintCounter {
        val saved = mutableMapOf<LyricsHint, Int>()
        override fun get(hint: LyricsHint) = saved[hint] ?: 0
        override fun set(hint: LyricsHint, uses: Int) { saved[hint] = uses }
    }

    @Test fun `a hint goes away after it was acted on twice and the count is kept`() {
        val hints = MemoryHints()
        val vm = LyricsViewModel(repo, io = dispatcher, hintCounter = hints)
        assertTrue(vm.hints.value.shows(LyricsHint.TAP))
        vm.hintUsed(LyricsHint.TAP)
        vm.hintUsed(LyricsHint.TAP)
        vm.hintUsed(LyricsHint.TAP)
        assertFalse(vm.hints.value.shows(LyricsHint.TAP))
        assertTrue(vm.hints.value.shows(LyricsHint.LISTEN))
        assertEquals(mapOf(LyricsHint.TAP to LyricsHints.USES), hints.saved)
    }

    @Test fun `the hint counts come back after a restart`() {
        val hints = MemoryHints().apply { saved[LyricsHint.LISTEN] = 2 }
        val vm = LyricsViewModel(repo, io = dispatcher, hintCounter = hints)
        assertFalse(vm.hints.value.shows(LyricsHint.LISTEN))
        assertTrue(vm.hints.value.shows(LyricsHint.TAP))
    }
}
