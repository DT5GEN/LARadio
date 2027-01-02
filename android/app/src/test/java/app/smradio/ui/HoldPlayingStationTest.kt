package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.smradio.data.Catalog
import app.smradio.data.DEFAULT_GENRES
import app.smradio.data.Region
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PORTRAIT = "ru-w411dp-h891dp"
private const val ON_ITS_SIDE = "ru-w891dp-h411dp-land"

/** The whole block of the playing station is held, not only the letters of its name: at home and in the car (D-232). */
@RunWith(RobolectricTestRunner::class)
// real fonts: the default stand-in measures every text wrong
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = PORTRAIT)
class HoldPlayingStationTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val radio = PlayerUi(stationId = "kpwr", stationName = "POWER", track = "Song", isPlaying = true)
    private val held = listOf("held kpwr")

    private fun show(content: @Composable () -> Unit) {
        // the level bars move for as long as the station plays: the clock is moved by hand
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalStationHold provides { events += "held $it" }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(500)
    }

    private fun mini(ui: PlayerUi = radio) = show {
        MiniPlayer(
            ui = ui, recPlay = RecPlayState(), onRecSeek = {}, onRecStop = {}, onToggle = { events += "toggle" }, onGoLive = null,
            onPrev = { events += "prev" }, onNext = { events += "next" }, onOfficial = {}, eqOn = false, onEq = { events += "eq" },
            rec = RecState(), onRec = { events += "rec" }, bufferedSec = MutableStateFlow(0), sleepEnd = MutableStateFlow(null), debug = false, onLog = {},
        )
    }

    private fun shell(ui: PlayerUi = radio) = show {
        LandscapeShell(
            ui = ui, eqOn = false, rec = RecState(), onRec = {}, canBack = false, onBack = {}, onToggle = { events += "toggle" }, onGoLive = null,
            onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {}, onLyrics = { events += "lyrics" }, lyricsReady = true, lyricsSynced = true,
        ) {}
    }

    private fun car(landscape: Boolean, ui: PlayerUi = radio) = show {
        CarScreen(
            catalog = Catalog(genres = DEFAULT_GENRES, stations = emptyList()), favorites = emptySet(), ui = ui, regions = listOf(Region("la")), regionId = "la",
            onRegion = {}, onPlay = { _, _ -> }, onToggle = { events += "toggle" }, onGoLive = null, onPrev = { events += "prev" }, onNext = {}, onExit = {},
            landscape = landscape, rec = RecState(), onRec = {}, onRecs = {},
        )
    }

    private fun node(text: String) = compose.onAllNodes(labelled(text, substring = true), useUnmergedTree = true).onFirst()
    private fun box(text: String): DpRect = node(text).getUnclippedBoundsInRoot()
    private val DpRect.middle get() = (top + bottom) / 2

    private fun touch(x: Dp, y: Dp, long: Boolean = true) {
        compose.onRoot().performTouchInput { Offset(x.toPx(), y.toPx()).let { if (long) longClick(it) else click(it) } }
        compose.mainClock.advanceTimeBy(1_000)
    }

    /** holds each point and expects the window from every one of them */
    private fun opensAt(vararg points: Pair<Dp, Dp>) {
        for ((x, y) in points) {
            events.clear()
            touch(x, y)
            assertEquals("$x, $y", held, events)
        }
    }

    @Test fun `the lamp, the song and the free room beside them open the window`() {
        mini()
        val name = box("POWER")
        // the button is wider than its sign
        val prev = box("⏮").let { (it.left + it.right) / 2 } - 22.dp
        opensAt(
            18.dp to name.middle, name.left + 5.dp to name.middle, box("ON AIR").let { it.left + 12.dp to it.middle }, prev - 6.dp to name.middle,
            name.left + 5.dp to box("Song").middle, prev - 6.dp to box("Song").middle,
        )
    }

    @Test fun `the block is as high as a finger`() {
        mini()
        val middle = (box("POWER").top + box("Song").bottom) / 2
        opensAt(150.dp to middle - 23.dp, 150.dp to middle + 23.dp)
    }

    @Test fun `a short touch changes nothing, the buttons do what they did`() {
        mini()
        touch(box("POWER").left + 5.dp, box("POWER").middle, long = false)
        touch(200.dp, box("Song").middle, long = false)
        assertEquals(emptyList<String>(), events)
        for (sign in listOf("⏮", "⏸", "⏭", "REC", "EQ")) box(sign).let { touch((it.left + it.right) / 2, it.middle, long = false) }
        assertEquals(listOf("prev", "toggle", "next", "rec", "eq"), events)
    }

    @Test fun `a screen reader finds it at the name`() {
        mini()
        compose.onAllNodes(labelled("POWER")).onFirst().performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(held, events)
    }

    @Test fun `a recording of the listener's own opens nothing`() {
        mini(radio.copy(fromRecording = true))
        touch(box("POWER").left + 5.dp, box("POWER").middle)
        touch(200.dp, box("Song").middle)
        assertEquals(emptyList<String>(), events)
    }

    @Config(qualifiers = ON_ITS_SIDE)
    @Test fun `on its side the whole line opens it, the lyrics keep their button`() {
        shell()
        val name = box("POWER")
        opensAt(16.dp to name.middle, name.left + 5.dp to name.middle, box("Song").let { it.left + 5.dp to it.middle }, 600.dp to name.middle, 300.dp to 409.dp)
        events.clear()
        box("ТЕКСТ").let { touch(it.left + 20.dp, it.middle, long = false); touch(it.left + 20.dp, it.middle - 20.dp, long = false) }
        assertEquals("the place around the button is still its own", listOf("lyrics", "lyrics"), events)
    }

    @Config(qualifiers = ON_ITS_SIDE)
    @Test fun `on its side a recording opens nothing`() {
        shell(radio.copy(fromRecording = true))
        touch(box("POWER").left + 5.dp, box("POWER").middle)
        assertEquals(emptyList<String>(), events)
    }

    @Test fun `in the car the name and the song open it, the buttons stay`() {
        car(landscape = false)
        val name = box("POWER")
        val middle = (name.top + box("Song").bottom) / 2
        opensAt(name.left + 5.dp to name.middle, 380.dp to name.middle, name.left + 5.dp to box("Song").middle, 200.dp to middle - 23.dp, 200.dp to middle + 23.dp)
        events.clear()
        touch(name.left + 5.dp, name.middle, long = false)
        box("⏮").let { touch((it.left + it.right) / 2, it.top + 3.dp, long = false) }
        assertEquals(listOf("prev"), events)
    }

    @Config(qualifiers = ON_ITS_SIDE)
    @Test fun `in the car on its side too`() {
        car(landscape = true)
        val name = box("POWER")
        opensAt(name.left + 5.dp to name.middle, 560.dp to name.middle, 300.dp to 409.dp)
    }

    @Test fun `in the car a recording opens nothing`() {
        car(landscape = false, radio.copy(fromRecording = true))
        touch(box("POWER").left + 5.dp, box("POWER").middle)
        assertEquals(emptyList<String>(), events)
    }
}
