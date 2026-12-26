package app.smradio.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.Song
import app.smradio.playback.AirClock
import app.smradio.playback.rec.RecState
import app.smradio.ui.nav.Destination
import app.smradio.ui.nav.NavViewModel
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-port")
class LyricsTurnTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val words = Lyrics(List(12) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false)
    private val catalog = Catalog(genres = listOf(Genre("g", "Pop", "Поп")), stations = listOf(Station(id = "s", name = "KDAY", genres = listOf("g"), streams = listOf(Stream("http://x")))))
    private val repo = object : LyricsRepository { override suspend fun find(song: Song) = words }
    private val song = Song("ГРАДУСЫ", "Я всегда помню о главном")
    private var now = 1_000_000L
    private val air = AirClock().apply { onStation("s"); onOpened(now, sounding = true) }

    private fun vmOf(activity: ComponentActivity) = ViewModelProvider(
        activity, viewModelFactory { initializer { LyricsViewModel(repo, io = Dispatchers.Unconfined, now = { now }, air = { air.heard(now) }) } },
    )[LyricsViewModel::class.java]

    private fun navOf(activity: ComponentActivity) = ViewModelProvider(
        activity, viewModelFactory { initializer { NavViewModel(createSavedStateHandle()) } },
    )[NavViewModel::class.java]

    private val phone = TurnedActivity(compose) { activity, landscape ->
        val vm = vmOf(activity)
        val nav = navOf(activity)
        val stack by nav.stack.collectAsState()
        val state by vm.state.collectAsState()
        val tap = vm.tap(radio = true)
        if (stack.top == Destination.CarRecordings) Text("recordings")
        else if (stack.inCar) CarScreen(
            catalog = catalog, favorites = emptySet(), ui = PlayerUi(stationId = "s", stationName = "Station", isPlaying = true),
            regions = emptyList(), regionId = "la", onRegion = {}, onPlay = { _, _ -> }, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onExit = nav::leaveCar,
            landscape = landscape, rec = RecState(), onRec = {}, onRecs = { nav.open(Destination.CarRecordings) },
            textOpen = stack.carText, onText = nav::showCarText,
            lyrics = CarLyrics(state, 0, position = { null }, playing = { true }, onShift = {}, onSetOffset = {}, tap = tap),
        ) else if (stack.top == Destination.Lyrics) LyricsScreen(
            state = state, offsetMs = 0, position = { null }, playing = { true }, landscape = landscape,
            onShift = {}, onSetOffset = {}, onRetry = {}, onBack = nav::back, tap = tap, onCar = { nav.openCar() },
        ) else Text("home")
    }

    private val nav get() = navOf(compose.activity)
    private fun has(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun press(text: String) { compose.onNodeWithText(text).performClick(); frames() }
    private fun car() { compose.runOnUiThread { nav.openCar() }; frames() }
    private fun systemBack() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; frames() }

    private fun open(car: Boolean = false) {
        compose.mainClock.autoAdvance = false
        phone.framed = false
        compose.runOnUiThread { if (car) nav.openCar() else nav.open(Destination.Lyrics) }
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
        car()
        assertEquals("open at once", listOf(2), lit())
        later(4_100)
        assertEquals(listOf(3), lit())
        compose.onNodeWithText("+5").performClick()
        frames()
        assertEquals(listOf(4), lit())
        press("‹ ВЫХОД")
        assertTrue("the usual page", has("Аа ПЕРЕВОД") || has("⧉ КОПИЯ"))
        later(4_000)
        assertEquals(listOf(5), lit())
    }

    @Test fun `the button under the upright text - the same line and shift, and back`() {
        open()
        tap(2)
        press("+0,5")
        later(3_600)
        assertEquals("8.0 + 0.5 + 3.6 s", listOf(3), lit())
        press("МАШИНА")
        assertTrue("the car", has("‹ ВЫХОД"))
        assertEquals(listOf(3), lit())
        press("‹ ВЫХОД")
        assertTrue("the usual page", has("⧉ КОПИЯ"))
        assertEquals(listOf(3), lit())
    }

    @Test fun `turned in the car, the way out still leads to the lyrics`() {
        open()
        tap(2)
        car()
        phone.turn(landscape = true)
        assertEquals(listOf(2), lit())
        assertFalse(has("Поп"))
        phone.turn(landscape = false)
        assertEquals(listOf(2), lit())
        systemBack()
        assertTrue(has("⧉ КОПИЯ"))
        assertEquals(listOf(2), lit())
    }

    @Test fun `the recordings of the car and a turn there keep the lyrics open`() {
        open(car = true)
        press("ЗАПИСИ")
        assertTrue(has("recordings"))
        phone.turn(landscape = true)
        compose.runOnUiThread { nav.back() }
        frames()
        assertTrue(has("Line 0"))
        assertFalse(has("Поп"))
    }

    @Test fun `closed in the car, the lyrics do not come back after it`() {
        open()
        car()
        press("♪ ТЕКСТ")
        assertTrue(has("Поп"))
        phone.turn(landscape = true)
        assertTrue(has("Поп"))
        press("‹ ВЫХОД")
        assertTrue(has("home"))
    }

    @Test fun `the back gesture leaves an open genre first, then the car`() {
        open(car = true)
        press("♪ ТЕКСТ")
        press("Поп")
        assertTrue(has("‹ ЖАНРЫ"))
        phone.turn(landscape = true)
        assertTrue("the genre is still open", has("‹ ЖАНРЫ"))
        systemBack()
        assertTrue(has("Поп"))
        systemBack()
        assertTrue(has("home"))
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
