package app.smradio.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.data.Catalog
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.Song
import app.smradio.playback.AirClock
import app.smradio.playback.rec.RecState
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The song began before the station was opened, so its place is known only from the line the listener has tapped. The
 * phone is turned, the car screen is opened: the same line goes on (user, 25.12).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w384dp-h832dp-port")
class LyricsTurnTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val words = Lyrics(List(12) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false)
    private val repo = object : LyricsRepository { override suspend fun find(song: Song) = words }
    private val song = Song("ГРАДУСЫ", "Я всегда помню о главном")
    private var now = 1_000_000L
    private val air = AirClock().apply { onStation("s"); onOpened(now, sounding = true) }
    private var inCar by mutableStateOf(false)

    private fun vmOf(activity: ComponentActivity) = ViewModelProvider(
        activity, viewModelFactory { initializer { LyricsViewModel(repo, io = Dispatchers.Unconfined, now = { now }, air = { air.heard(now) }) } },
    )[LyricsViewModel::class.java]

    private val phone = TurnedActivity(compose) { activity, landscape ->
        val vm = vmOf(activity)
        val state by vm.state.collectAsState()
        val tap = vm.tap(radio = true)
        if (inCar) CarScreen(
            catalog = Catalog(), favorites = emptySet(), ui = PlayerUi(stationId = "s", stationName = "Station", isPlaying = true),
            regions = emptyList(), regionId = "la", onRegion = {}, onPlay = { _, _ -> }, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onExit = {},
            landscape = landscape, rec = RecState(), onRec = {}, onRecs = {},
            lyrics = CarLyrics(state, 0, position = { null }, playing = { true }, onShift = {}, onSetOffset = {}, tap = tap),
        ) else LyricsScreen(
            state = state, offsetMs = 0, position = { null }, playing = { true }, landscape = landscape,
            onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {}, tap = tap,
        )
    }

    private fun open(car: Boolean = false) {
        compose.mainClock.autoAdvance = false
        phone.framed = !car
        inCar = car
        load(song)
        phone.open()
        frames()
        if (car) { compose.onNodeWithText("♪ ТЕКСТ").performClick(); frames() }
    }

    private fun load(song: Song?) = compose.runOnUiThread { vmOf(compose.activity).load(song) }
    /** frame by frame: a page that has just opened is laid out between them */
    private fun frames() = repeat(40) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun later(ms: Long) { now += ms; frames() }
    private fun tap(line: Int) { compose.onNodeWithText("Line $line").performClick(); frames() }

    /** the bold lines on the screen */
    private fun lit(): List<Int> = words.lines.indices.filter { i ->
        val name = "Line $i"
        if (compose.onAllNodesWithText(name).fetchSemanticsNodes().isEmpty()) return@filter false
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(name).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
        out.single().layoutInput.style.fontWeight == FontWeight.Bold
    }

    @Test fun `the line goes on over a turn and a turn back, with the timing the listener set`() {
        open()
        assertEquals("the place is not known", emptyList<Int>(), lit())
        tap(2)
        assertEquals(listOf(2), lit())
        compose.onNodeWithText("+0,5").performClick()
        now += 3_600
        phone.turn(landscape = true)
        assertEquals("8.0 + 0.5 + 3.6 s, from the first frame", listOf(3), lit())
        later(4_000)
        assertEquals("it runs on", listOf(4), lit())
        now += 4_000
        phone.turn(landscape = false)
        assertEquals(listOf(5), lit())
        later(4_000)
        assertEquals(listOf(6), lit())
    }

    @Test fun `the same in the car`() {
        open(car = true)
        tap(2)
        assertEquals(listOf(2), lit())
        now += 4_100
        phone.turn(landscape = true)
        assertEquals(listOf(3), lit())
        now += 4_000
        phone.turn(landscape = false)
        assertEquals(listOf(4), lit())
    }

    @Test fun `the car goes on from the line tapped on the lyrics page, and back`() {
        open()
        tap(2)
        phone.framed = false
        inCar = true
        phone.open()
        frames()
        compose.onNodeWithText("♪ ТЕКСТ").performClick()
        later(4_100)
        assertEquals(listOf(3), lit())
        compose.onNodeWithText("+5").performClick()
        frames()
        assertEquals(listOf(4), lit())
        phone.framed = true
        inCar = false
        phone.open()
        later(4_000)
        assertEquals(listOf(5), lit())
    }

    @Test fun `another song begins without the clock`() {
        open()
        tap(2)
        load(Song("Drake", "Nokia"))
        phone.turn(landscape = true)
        frames()
        assertEquals(emptyList<Int>(), lit())
    }

    @Test fun `on pause the line stands, then goes on, a jump to the live broadcast moves it`() {
        open()
        tap(2)
        air.onSound(false, now)
        later(60_000)
        assertEquals("on pause", listOf(2), lit())
        air.onSound(true, now)
        later(4_100)
        assertEquals("the sound goes on from the same place", listOf(3), lit())
        air.onSound(false, now)
        later(8_000)
        air.onOpened(now, sounding = true)
        frames()
        // 12.1 s heard, 68 s of the broadcast skipped: the song has ended, its last line stays
        assertEquals(listOf(11), lit())
    }
}
