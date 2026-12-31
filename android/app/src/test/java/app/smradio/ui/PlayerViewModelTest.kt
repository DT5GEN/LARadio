package app.smradio.ui

import app.smradio.playback.OfflineOffer
import app.smradio.data.Catalog
import app.smradio.data.ListenerPrefs
import app.smradio.data.Settings
import app.smradio.data.SettingsRepository
import app.smradio.data.Station
import app.smradio.data.StationCatalog
import app.smradio.data.Stream
import app.smradio.lyrics.Song
import app.smradio.playback.LastStation
import app.smradio.playback.LiveStats
import app.smradio.playback.MediaIds
import app.smradio.playback.RadioPlayer
import app.smradio.playback.SessionExtras
import app.smradio.playback.RadioPlayer.State
import app.smradio.playback.dsp.EqState
import app.smradio.playback.dsp.Equalizer
import app.smradio.playback.rec.RecMeta
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.playback.rec.Recording
import app.smradio.playback.rec.RecordingLibrary
import app.smradio.playback.rec.SongClock
import app.smradio.playback.rec.SongRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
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
        var shuffled = false
        var startMs: Long? = null
        override fun setItems(ids: List<String>, index: Int, startMs: Long?) {
            calls += "set ${ids.joinToString(",")} @$index"; itemCount = ids.size; currentId = ids[index]; this.startMs = startMs
        }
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
        override fun setShuffle(on: Boolean) { shuffled = on }
        override fun setVolume(v: Float) { calls += "volume $v" }
    }

    private class FakeSession : PlayerSession {
        val player = FakePlayer()
        var snap = SessionSnapshot()
        var change: () -> Unit = {}
        var extras: (SessionExtras) -> Unit = {}
        var released = false
        override fun connect(onChange: () -> Unit, onExtras: (SessionExtras) -> Unit, onReady: (PlaybackActions) -> Unit) {
            change = onChange; extras = onExtras
            onReady(PlaybackActions(player))
        }
        override fun snapshot() = snap
        override fun release() { released = true }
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
        var stoppedBackground = 0
        override fun toggle(meta: RecMeta?) { toggles += meta }
        override fun songClock() = clock
        override fun disarm() { disarmed++ }
        override fun stopBackground() { stoppedBackground++ }
    }

    private class FakeEq : Equalizer {
        override val state = MutableStateFlow(EqState())
        override fun update(enabled: Boolean, gains: List<Float>) { state.value = EqState(enabled, gains) }
        override fun compare(on: Boolean) = Unit
    }

    private class FakeSettings : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        override fun update(block: (Settings) -> Settings) { settings.value = block(settings.value) }
    }

    private class FakeLibrary(list: List<Recording> = emptyList()) : RecordingLibrary {
        override val items: StateFlow<List<Recording>> = MutableStateFlow(list)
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

    private fun recording(id: String) = Recording(id, "content://$id", "$id.m4a", "Song $id", timeMs = 0, sizeBytes = 1, durationSec = 200)
    private val r1 = recording("r1")
    private val r2 = recording("r2")
    private val library = FakeLibrary(listOf(r1, r2))

    private fun vm(visible: StateFlow<Boolean> = MutableStateFlow(true)) = PlayerViewModel(
        session, catalog, prefs, recorder, eq, settings, library, flag, visible,
        io = dispatcher, housekeeping = { housekeeping++ },
    )

    /** the session now plays saved recording [id] */
    private fun playingRecording(id: String, positionMs: Long = 0) {
        session.snap = SessionSnapshot(mediaId = MediaIds.recording(id), isPlaying = true, playWhenReady = true, positionMs = positionMs, durationMs = 200_000)
        session.change()
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() {
        LiveStats.behindSec.value = 0
        LiveStats.missedSec.value = 0
        Dispatchers.resetMain()
    }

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

    // ---- the radio

    @Test fun `holding play goes back to the live broadcast and drops the station error`() {
        val vm = vm()
        vm.play(b, listOf(b))
        session.snap = SessionSnapshot(mediaId = "b")
        session.extras(SessionExtras(errorStationId = "b"))
        vm.goLive()
        session.change()
        assertEquals("live", session.player.calls.last())
        assertFalse(vm.ui.value.failed)
    }

    @Test fun `next and previous go along the list`() {
        val vm = vm()
        vm.next()
        vm.previous()
        assertEquals(listOf("next", "previous"), session.player.calls)
    }

    @Test fun `a station missing from its own list is not sent to the player`() {
        vm().play(a, listOf(b, c))
        assertTrue(session.player.calls.isEmpty())
    }

    @Test fun `a station that cannot play is left out of the list`() {
        val silent = Station("s", "Silent", streams = emptyList())
        vm().play(b, listOf(silent, a, b))
        assertEquals("set a,b @1", session.player.calls.first())
    }

    @Test fun `an empty voice request resumes the radio, a request with no match does nothing`() {
        val vm = vm()
        vm.playFromSearch("zzzz qqqq")
        assertTrue(session.player.calls.isEmpty())
        vm.playFromSearch(" ")
        assertEquals(listOf("play"), session.player.calls)
    }

    @Test fun `an empty voice request does not pause what already plays`() {
        val vm = vm()
        session.snap = SessionSnapshot(mediaId = "b", isPlaying = true, playWhenReady = true)
        session.change()
        vm.playFromSearch("")
        assertTrue(session.player.calls.isEmpty())
    }

    @Test fun `the voice assistant keeps a station without genres in its own region`() {
        vm().playFromSearch("charlie")
        assertEquals("set a,b,c @2", session.player.calls.first())
    }

    @Test fun `a switched off radio shows as off`() {
        val vm = vm()
        vm.play(b, listOf(b))
        vm.powerOff()
        session.snap = SessionSnapshot(mediaId = "b")
        session.change()
        assertTrue(vm.ui.value.off)
        assertTrue(recorder.toggles.isEmpty())
    }

    @Test fun `the time behind the broadcast and the missed part come from the player`() {
        val vm = vm()
        LiveStats.behindSec.value = 135
        LiveStats.missedSec.value = 20
        assertEquals(135, vm.ui.value.behindSec)
        assertEquals(20, vm.ui.value.missedSec)
    }

    @Test fun `without the recorder clock the radio song is the title the station sends`() {
        val vm = vm()
        session.snap = SessionSnapshot(mediaId = "b", itemTitle = "Bravo")
        session.extras(SessionExtras(track = "Queen - Bohemian Rhapsody"))
        assertEquals(Song("Queen", "Bohemian Rhapsody") to null, vm.radioSong())
    }

    @Test fun `without any title there is no song for the lyrics`() = assertEquals(null to null, vm().radioSong())

    // ---- REC

    @Test fun `waiting for the next song and the background recording are cancelled on request`() {
        val vm = vm()
        vm.cancelArm()
        vm.stopBackground()
        assertEquals(1, recorder.disarmed)
        assertEquals(1, recorder.stoppedBackground)
    }

    @Test fun `REC on a station outside the catalog takes the name the session shows`() {
        settings.settings.value = Settings(recMode = 1)
        val vm = vm()
        session.snap = SessionSnapshot(mediaId = "x", itemTitle = "Xray FM")
        session.change()
        vm.toggleRecord()
        assertEquals(RecMeta("x", "Xray FM", emptyList(), continuous = true, wholeOnly = false), recorder.toggles.single())
    }

    // ---- saved recordings

    @Test fun `a saved recording plays inside its list from the start`() {
        vm().playRecording(r2, listOf(r1, r2))
        assertEquals("set ${MediaIds.recording("r1")},${MediaIds.recording("r2")} @1", session.player.calls.first())
        assertEquals(0L, session.player.startMs)
        assertFalse(session.player.shuffled)
    }

    @Test fun `with the shuffle switch on the recordings play in a random order`() {
        val vm = vm()
        vm.setRecShuffle(true)
        vm.playRecording(r1, listOf(r1, r2))
        assertTrue(session.player.shuffled)
    }

    @Test fun `the shuffle switch applies at once only while recordings play`() {
        val vm = vm()
        vm.setRecShuffle(true)
        assertFalse(session.player.shuffled)
        playingRecording("r1")
        vm.setRecShuffle(true)
        assertTrue(session.player.shuffled)
    }

    @Test fun `a recording is paused, moved by the progress bar and switched`() {
        val vm = vm()
        vm.playRecording(r1, listOf(r1, r2))
        session.player.durationMs = 200_000
        vm.toggleRecPlay()
        vm.seekRec(0.25f)
        vm.nextRec()
        vm.previousRec()
        assertEquals(listOf("pause", "seek 50000", "next", "previous"), session.player.calls.drop(3))
    }

    @Test fun `the progress bar of a playing recording moves only while the app is on screen`() {
        val visible = MutableStateFlow(true)
        val vm = vm(visible)
        playingRecording("r1", positionMs = 1_000)
        session.snap = session.snap!!.copy(positionMs = 5_000)
        dispatcher.scheduler.advanceTimeBy(600)
        assertEquals(5_000, vm.recPlay.value.posMs)

        visible.value = false
        // the tick already waiting ends, then the loop sleeps until the app is back
        dispatcher.scheduler.advanceTimeBy(600)
        session.snap = session.snap!!.copy(positionMs = 9_000)
        dispatcher.scheduler.advanceTimeBy(5_000)
        assertEquals(5_000, vm.recPlay.value.posMs)

        visible.value = true
        dispatcher.scheduler.advanceTimeBy(600)
        assertEquals(9_000, vm.recPlay.value.posMs)
    }

    @Test fun `a paused recording does not move the progress bar`() {
        val vm = vm()
        playingRecording("r1", positionMs = 1_000)
        session.snap = session.snap!!.copy(isPlaying = false, positionMs = 7_000)
        session.change()
        session.snap = session.snap!!.copy(positionMs = 9_000)
        dispatcher.scheduler.advanceTimeBy(2_000)
        assertEquals(7_000, vm.recPlay.value.posMs)
    }

    @Test fun `a lyrics paragraph from a recording pauses at its end`() {
        val vm = vm()
        vm.playClip("r1", startMs = 10_000, endMs = 20_000)
        assertEquals(listOf("set ${MediaIds.recording("r1")} @0", "prepare", "play"), session.player.calls)
        assertEquals(10_000L, session.player.startMs)

        session.player.positionMs = 15_000
        dispatcher.scheduler.advanceTimeBy(200)
        assertFalse("pause" in session.player.calls)

        session.player.positionMs = 20_000
        dispatcher.scheduler.advanceTimeBy(100)
        assertEquals("pause", session.player.calls.last())

        val after = session.player.calls.size
        dispatcher.scheduler.advanceTimeBy(1_000)
        assertEquals(after, session.player.calls.size)
    }

    @Test fun `the next paragraph of the same recording only moves the position`() {
        val vm = vm()
        vm.playClip("r1", startMs = 10_000, endMs = 20_000)
        vm.playClip("r1", startMs = 30_000, endMs = 40_000)
        assertEquals(listOf("seek 30000", "play"), session.player.calls.drop(3))
        session.player.positionMs = 25_000
        dispatcher.scheduler.advanceTimeBy(500)
        assertFalse("pause" in session.player.calls)
    }

    @Test fun `leaving the recordings puts the last station back paused`() {
        prefs.lastStation.value = LastStation("b", listOf("a", "b"))
        vm().stopRec()
        assertEquals(listOf("pause", "set a,b @1"), session.player.calls)
    }

    @Test fun `leaving the recordings without a last station empties the player`() {
        vm().stopRec()
        assertEquals(listOf("pause", "clear"), session.player.calls)
    }

    @Test fun `a recording deleted while it plays is left first, another one is not`() {
        val vm = vm()
        playingRecording("r1")
        vm.leaveIfPlaying(r2)
        assertTrue(session.player.calls.isEmpty())
        vm.leaveIfPlaying(r1)
        assertEquals(listOf("pause", "clear"), session.player.calls)
    }

    @Test fun `a recording comes back after process death where it was paused`() {
        prefs.lastPlayed.value = LastStation(MediaIds.recording("r2"), listOf(MediaIds.recording("r1"), MediaIds.recording("r2")), positionMs = 42_000)
        vm()
        assertEquals("set ${MediaIds.recording("r1")},${MediaIds.recording("r2")} @1", session.player.calls.single())
        assertEquals(42_000L, session.player.startMs)
    }

    @Test fun `a station comes back from its start, not from an old position`() {
        prefs.lastPlayed.value = LastStation("b", listOf("a", "b"), positionMs = 42_000)
        vm()
        assertNull(session.player.startMs)
    }

    @Test fun `a recording stopped at its very start comes back without a position`() {
        prefs.lastPlayed.value = LastStation(MediaIds.recording("r1"), listOf(MediaIds.recording("r1")))
        vm()
        assertNull(session.player.startMs)
    }

    // ---- the session

    @Test fun `the session is let go when the player screen is gone for good`() {
        val store = ViewModelStore()
        ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = vm() as T
            },
        )[PlayerViewModel::class.java]
        assertFalse(session.released)
        store.clear()
        assertTrue(session.released)
    }

    @Test fun `every control waits for the session`() {
        val idle = object : PlayerSession {
            // the controller reports a change before it has read the player
            override fun connect(onChange: () -> Unit, onExtras: (SessionExtras) -> Unit, onReady: (PlaybackActions) -> Unit) = onChange()
            override fun snapshot(): SessionSnapshot? = null
            override fun release() = Unit
        }
        recorder.state.value = RecState(recording = true)
        val vm = PlayerViewModel(idle, catalog, prefs, recorder, eq, settings, library, flag, MutableStateFlow(true), io = dispatcher)
        vm.goLive(); vm.powerOff(); vm.next(); vm.previous()
        vm.playRecording(r1, listOf(r1)); vm.playClip("r1", 0, 1_000); vm.toggleRecPlay(); vm.seekRec(0.5f)
        vm.nextRec(); vm.previousRec(); vm.stopRec(); vm.setRecShuffle(true)
        assertTrue(recorder.toggles.isEmpty())
        assertEquals(PlayerUi(), vm.ui.value)
        assertEquals(RecPlayState(), vm.recPlay.value)
    }

    @Test fun `files of the listener's own play in their order, though the recordings are shuffled`() {
        val vm = vm()
        vm.setRecShuffle(true)
        vm.playOpened(listOf(r2.copy(id = "open-1"), r1.copy(id = "open-2")))
        assertEquals("set rec:open-1,rec:open-2 @0", session.player.calls.first())
        assertFalse(session.player.shuffled)
        assertTrue("play" in session.player.calls)
    }

    @Test fun `a file that has opened the app plays when the player is there`() {
        val late = object : PlayerSession {
            val player = FakePlayer()
            var ready: ((PlaybackActions) -> Unit)? = null
            override fun connect(onChange: () -> Unit, onExtras: (SessionExtras) -> Unit, onReady: (PlaybackActions) -> Unit) { ready = onReady }
            override fun snapshot(): SessionSnapshot? = null
            override fun release() {}
        }
        val vm = PlayerViewModel(late, catalog, prefs, recorder, eq, settings, library, flag, MutableStateFlow(true), io = dispatcher)
        vm.playOpened(listOf(r1.copy(id = "open-1")))
        assertTrue(late.player.calls.isEmpty())
        late.ready!!(PlaybackActions(late.player))
        assertEquals("set rec:open-1 @0", late.player.calls.first())
        assertEquals("the last station does not take its place", "rec:open-1", late.player.currentId)
    }

    // ---- no network (D-229)

    @Test fun `the recordings that are offered play in an order of their own, the shuffle switch stays`() {
        val vm = vm()
        session.snap = SessionSnapshot(mediaId = "a", itemTitle = "Alpha", playWhenReady = true)
        session.extras(SessionExtras(offer = OfflineOffer.Offer.RECORDINGS))
        assertTrue("nothing by itself", session.player.calls.isEmpty())
        vm.acceptOffer()
        assertEquals(2, session.player.itemCount)
        assertTrue(MediaIds.isRecording(session.player.currentId!!))
        assertFalse(session.player.shuffled)
        assertFalse(flag.on)
        assertTrue("play" in session.player.calls)
    }

    @Test fun `back to the radio plays the same station in its list`() {
        prefs.lastStation.value = LastStation("b", listOf("a", "b", "c"), 0)
        val vm = vm()
        playingRecording("r1")
        session.extras(SessionExtras(offer = OfflineOffer.Offer.RADIO))
        session.player.calls.clear()
        vm.acceptOffer()
        assertEquals(listOf("set a,b,c @1", "prepare", "play"), session.player.calls)
    }

    @Test fun `a station of a link plays among the stations of its genre`() {
        vm().playInGenre(a)
        assertEquals(listOf("set a,b @0", "prepare", "play"), session.player.calls)
    }
}
