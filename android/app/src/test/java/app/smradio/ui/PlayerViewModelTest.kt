package app.smradio.ui

import app.smradio.data.Catalog
import app.smradio.data.ListenerPrefs
import app.smradio.data.Settings
import app.smradio.data.SettingsRepository
import app.smradio.data.Station
import app.smradio.data.StationCatalog
import app.smradio.data.Stream
import app.smradio.lyrics.Song
import app.smradio.playback.LastStation
import app.smradio.playback.RadioPlayer
import app.smradio.playback.SessionExtras
import app.smradio.playback.RadioPlayer.State
import app.smradio.playback.dsp.EqState
import app.smradio.playback.dsp.Equalizer
import app.smradio.playback.rec.RecMeta
import app.smradio.playback.rec.RecState
import app.smradio.playback.rec.Recording
import app.smradio.playback.rec.RecordingLibrary
import app.smradio.playback.rec.SongClock
import app.smradio.playback.rec.SongRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The player screen logic, tested with a fake media session and in-memory stores. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {
    private class FakePlayer : RadioPlayer {
        val calls = mutableListOf<String>()
        override var currentId: String? = null
        override var itemCount = 0
        override var playWhenReady = false
        override var state = State.IDLE
        override var durationMs: Long? = null
        override var positionMs = 0L
        override fun setItems(ids: List<String>, index: Int, startMs: Long?) { calls += "set ${ids.joinToString(",")} @$index"; itemCount = ids.size; currentId = ids[index] }
        override fun prepare() { calls += "prepare" }
        override fun play() { calls += "play"; playWhenReady = true; state = State.READY }
        override fun pause() { calls += "pause"; playWhenReady = false }
        override fun seekTo(ms: Long) { calls += "seek $ms"; positionMs = ms }
        override fun seekToStart() { calls += "start" }
        override fun next() { calls += "next" }
        override fun previous() { calls += "previous" }
        override fun clear() { calls += "clear"; itemCount = 0; currentId = null }
        override fun goLive() { calls += "live" }
        override fun stop() { calls += "stop"; playWhenReady = false; state = State.IDLE }
        override fun setShuffle(on: Boolean) = Unit
    }

    private class FakeSession : PlayerSession {
        val player = FakePlayer()
        var snap = SessionSnapshot()
        var change: () -> Unit = {}
        var extras: (SessionExtras) -> Unit = {}
        override fun connect(onChange: () -> Unit, onExtras: (SessionExtras) -> Unit, onReady: (PlaybackActions) -> Unit) {
            change = onChange; extras = onExtras
            onReady(PlaybackActions(player))
        }
        override fun snapshot() = snap
        override fun release() = Unit
    }

    private class FakeCatalog(stations: List<Station>) : StationCatalog {
        override val catalog = MutableStateFlow(Catalog(stations = stations))
        override val full: Catalog get() = catalog.value
        override var hideDead = true
        var refreshed = 0
        override suspend fun refresh() { refreshed++ }
    }

    private class FakePrefs : ListenerPrefs {
        override val favorites = MutableStateFlow(emptySet<String>())
        override val region = MutableStateFlow("la")
        override val selectedRegions = MutableStateFlow(listOf("la"))
        override val lastStation = MutableStateFlow<LastStation?>(null)
        override val lastPlayed = MutableStateFlow<LastStation?>(null)
        var savedEq: EqState? = null
        override suspend fun saveRegion(id: String) { region.value = id }
        override suspend fun toggleFavorite(stationId: String) {
            favorites.value = favorites.value.let { if (stationId in it) it - stationId else it + stationId }
        }
        override suspend fun saveEq(state: EqState) { savedEq = state }
    }

    private class FakeRecorder : SongRecorder {
        override val state = MutableStateFlow(RecState())
        val toggles = mutableListOf<RecMeta?>()
        var clock: SongClock? = null
        var disarmed = 0
        override fun toggle(meta: RecMeta?) { toggles += meta }
        override fun songClock() = clock
        override fun disarm() { disarmed++ }
        override fun stopBackground() = Unit
    }

    private class FakeEq : Equalizer {
        override val state = MutableStateFlow(EqState())
        override fun update(enabled: Boolean, gains: List<Float>) { state.value = EqState(enabled, gains) }
    }

    private class FakeSettings : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        override fun update(block: (Settings) -> Settings) { settings.value = block(settings.value) }
    }

    private class FakeLibrary : RecordingLibrary {
        override val items: StateFlow<List<Recording>> = MutableStateFlow(emptyList())
        override fun remove(id: String) = Unit
    }

    private class MemoryFlag(var on: Boolean = false) : PlayerViewModel.Flag {
        override fun get() = on
        override fun set(on: Boolean) { this.on = on }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val stream = listOf(Stream("https://x/a.mp3"))
    private val a = Station("a", "Alpha", genres = listOf("pop"), streams = stream)
    private val b = Station("b", "Bravo", genres = listOf("rock", "pop"), streams = stream)
    private val c = Station("c", "Charlie", streams = stream)
    private val session = FakeSession()
    private val catalog = FakeCatalog(listOf(a, b, c))
    private val prefs = FakePrefs()
    private val recorder = FakeRecorder()
    private val eq = FakeEq()
    private val settings = FakeSettings()
    private val flag = MemoryFlag()
    private var housekeeping = 0

    private fun vm() = PlayerViewModel(
        session, catalog, prefs, recorder, eq, settings, FakeLibrary(), flag, MutableStateFlow(true),
        io = dispatcher, housekeeping = { housekeeping++ },
    )

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `the catalog is refreshed and the recordings are checked once at start`() {
        vm()
        assertEquals(1, catalog.refreshed)
        assertEquals(1, housekeeping)
    }

    @Test fun `a station plays inside the list it was chosen from`() {
        vm().play(b, listOf(a, b, c))
        assertEquals(listOf("set a,b,c @1", "prepare", "play"), session.player.calls)
    }

    @Test fun `the last station comes back paused after process death`() {
        prefs.lastPlayed.value = LastStation("b", listOf("a", "b", "gone"))
        vm()
        assertEquals("set a,b @1", session.player.calls.first())
        assertFalse("play" in session.player.calls)
    }

    @Test fun `a last station that left the catalog is not put back`() {
        prefs.lastPlayed.value = LastStation("gone", listOf("gone"))
        vm()
        assertTrue(session.player.calls.isEmpty())
    }

    @Test fun `the session is shown in the player bar`() {
        val vm = vm()
        session.snap = SessionSnapshot(mediaId = "b", itemTitle = "Bravo", isPlaying = true, playWhenReady = true)
        session.extras(SessionExtras(kbps = 128, format = "aac", track = "Artist - Song"))
        val ui = vm.ui.value
        assertEquals("b", ui.stationId)
        assertEquals("Bravo", ui.stationName)
        assertEquals("Artist - Song", ui.track)
        assertTrue(ui.isPlaying)
    }

    @Test fun `a station error stays until the user acts`() {
        val vm = vm()
        session.snap = SessionSnapshot(mediaId = "b")
        session.extras(SessionExtras(errorStationId = "b"))
        assertTrue(vm.ui.value.failed)
        vm.togglePlay()
        session.change()
        assertFalse(vm.ui.value.failed)
    }

    @Test fun `switching off saves the song being recorded first`() {
        val vm = vm()
        vm.play(b, listOf(b))
        recorder.state.value = RecState(recording = true)
        vm.powerOff()
        assertEquals(listOf<RecMeta?>(null), recorder.toggles)
        assertTrue("stop" in session.player.calls)
    }

    @Test fun `REC carries the station, its genres and the record mode`() {
        settings.settings.value = Settings(recMode = 2)
        val vm = vm()
        session.snap = SessionSnapshot(mediaId = "b", itemTitle = "Bravo")
        session.change()
        vm.toggleRecord()
        assertEquals(RecMeta("b", "Bravo", listOf("rock", "pop"), continuous = false, wholeOnly = true), recorder.toggles.single())
    }

    @Test fun `the voice assistant plays the best match inside its genre`() {
        vm().playFromSearch("bravo")
        // Bravo's first genre is rock: Alpha (pop only) is not in its list
        assertEquals("set b @0", session.player.calls.first())
    }

    @Test fun `the radio song comes from the recorder clock`() {
        recorder.clock = SongClock("Queen - Bohemian Rhapsody", 42_000)
        val (song, at) = vm().radioSong()
        assertEquals(Song("Queen", "Bohemian Rhapsody"), song)
        assertEquals(42_000L, at)
    }

    @Test fun `the equalizer is applied and saved`() {
        val vm = vm()
        vm.setEq(true, listOf(3f, -2f))
        assertEquals(EqState(true, listOf(3f, -2f)), eq.state.value)
        assertEquals(eq.state.value, prefs.savedEq)
    }

    @Test fun `the shuffle switch is kept between launches`() {
        vm().setRecShuffle(true)
        assertTrue(flag.on)
        assertTrue(vm().recShuffle.value)
    }

    @Test fun `region and favourites go to the preferences`() {
        val vm = vm()
        vm.setRegion("se")
        vm.toggleFavorite("a")
        assertEquals("se", prefs.region.value)
        assertEquals(setOf("a"), prefs.favorites.value)
    }

    @Test fun `nothing is sent before the session is connected`() {
        val idle = object : PlayerSession {
            override fun connect(onChange: () -> Unit, onExtras: (SessionExtras) -> Unit, onReady: (PlaybackActions) -> Unit) = Unit
            override fun snapshot(): SessionSnapshot? = null
            override fun release() = Unit
        }
        val vm = PlayerViewModel(idle, catalog, prefs, recorder, eq, settings, FakeLibrary(), flag, MutableStateFlow(true), io = dispatcher)
        vm.play(a, listOf(a))
        vm.togglePlay()
        assertNull(vm.ui.value.stationId)
    }
}
