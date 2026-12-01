package app.smradio.ui

import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.OffsetStore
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

    private class FakeOffsets : OffsetStore {
        val saved = mutableMapOf<String, Long>()
        override fun get(station: String): Long? = saved[station]
        override fun put(station: String, ms: Long) { saved[station] = ms }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val repo = FakeRepo()
    private val offsets = FakeOffsets()
    private lateinit var vm: LyricsViewModel
    private val umbrella = Song("Rihanna", "Umbrella")

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = LyricsViewModel(repo, offsets, io = dispatcher)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `lyrics of the song are loaded`() {
        vm.load(umbrella)
        val s = vm.state.value
        assertEquals(umbrella, s.song)
        assertFalse(s.loading)
        assertEquals("Ella ella", s.lyrics!!.lines.single().text)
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

    // a station's titles come late by about the same time for every song: one adjustment serves the next songs
    @Test fun `a shift is remembered for the station and used for its next song`() {
        vm.load(umbrella, station = "real")
        vm.shift(+10_000)
        vm.load(Song("Drake", "Nokia"), station = "real")
        assertEquals(10_000L, vm.offsetMs.value)
        assertEquals(10_000L, offsets.saved["real"])
    }

    @Test fun `another station starts from its own shift`() {
        vm.load(umbrella, station = "real")
        vm.shift(+10_000)
        vm.load(Song("Drake", "Nokia"), station = "power")
        assertEquals(0L, vm.offsetMs.value)
    }

    @Test fun `tapping the line that is sung sets the shift exactly`() {
        vm.load(umbrella, station = "real")
        vm.setOffset(12_345)
        assertEquals(12_345L, vm.offsetMs.value)
        assertEquals(12_345L, offsets.saved["real"])
    }

    @Test fun `a saved song is not tied to a station`() {
        vm.load(umbrella, station = null)
        vm.shift(+5_000)
        assertTrue(offsets.saved.isEmpty())
    }
}
