package app.smradio.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The signs of the player are drawn by the app: some phones have no letter for "⏸ ⏮ ⏭" and show an orange emoji square
 * inside the green button (25.12).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp-xhdpi")
class PlayerIconsTest {
    @get:Rule val compose = createComposeRule()

    private val station = Station(id = "s", name = "KDAY", genres = listOf("g"), streams = listOf(Stream("http://x")))
    private val catalog = Catalog(genres = listOf(Genre("g", "Pop", "Поп")), stations = listOf(station))
    private val rec = Recording("r", "file:///r.mp3", "r.mp3", "Song", "Artist", "s", "KDAY", listOf("g"), 1, 10, 200)

    private fun ui(playing: Boolean) = PlayerUi(stationId = "s", stationName = "KDAY", isPlaying = playing, behindSec = if (playing) 0 else 600)

    @Composable private fun Panel(playing: Boolean) = MiniPlayer(
        ui = ui(playing), recPlay = RecPlayState(), onRecSeek = {}, onRecStop = {}, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {},
        onOfficial = {}, eqOn = false, onEq = {}, rec = RecState(), onRec = {}, bufferedSec = MutableStateFlow(0), sleepEnd = MutableStateFlow(null),
        debug = false, onLog = {},
    )

    @Composable private fun Side(playing: Boolean) = LandscapeShell(
        ui = ui(playing), eqOn = false, rec = RecState(), onRec = {}, canBack = false, onBack = {}, onToggle = {}, onGoLive = null,
        onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {},
    ) {}

    @Composable private fun Car(playing: Boolean, landscape: Boolean) = CarScreen(
        catalog = catalog, favorites = emptySet(), ui = ui(playing), regions = emptyList(), regionId = "la", onRegion = {},
        onPlay = { _, _ -> }, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onExit = {}, landscape = landscape,
        rec = RecState(), onRec = {}, onRecs = {},
    )

    @Composable private fun Recordings(playing: Boolean) = RecordingsScreen(
        recs = listOf(rec), genres = catalog.genres, play = RecPlayState(id = "r", playing = playing, durMs = 200_000), landscape = false, onBack = {},
        onPlay = { _, _ -> }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {}, onSchedule = {},
    )

    private fun show(content: @Composable () -> Unit) {
        // the level bars never rest
        compose.mainClock.autoAdvance = false
        compose.setContent(content)
        compose.mainClock.advanceTimeBy(300)
    }

    private fun drawn(playing: Boolean) = listOf("⏮", if (playing) "⏸" else "▶", "⏭").map { sign ->
        val node = compose.onNode(labelled(sign), useUnmergedTree = true).assertIsDisplayed()
        assertEquals("$sign is drawn, not written", null, node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text))
        node.getUnclippedBoundsInRoot()
    }

    @Test fun `the panel draws its signs - playing`() { show { Panel(true) }; drawn(true) }
    @Test fun `the panel draws its signs - paused`() { show { Panel(false) }; drawn(false) }
    @Test fun `the car - playing`() { show { Car(true, landscape = false) }; drawn(true) }
    @Test fun `the car - paused`() { show { Car(false, landscape = false) }; drawn(false) }
    @Test fun `the recordings - playing`() { show { Recordings(true) }; drawn(true) }
    @Test fun `the recordings - paused`() { show { Recordings(false) }; drawn(false) }

    @Test
    @Config(qualifiers = "ru-w891dp-h411dp-land-xhdpi")
    fun `the side column`() { show { Side(true) }; drawn(true) }

    @Test
    @Config(qualifiers = "ru-w891dp-h411dp-land-xhdpi")
    fun `the car on the side`() { show { Car(false, landscape = true) }; drawn(false) }

    /** how much of [c] is neither [a], nor [b], nor a mix of them at an edge */
    private fun strange(c: Color, a: Color, b: Color): Float {
        val dr = b.red - a.red; val dg = b.green - a.green; val db = b.blue - a.blue
        val t = (((c.red - a.red) * dr + (c.green - a.green) * dg + (c.blue - a.blue) * db) / (dr * dr + dg * dg + db * db)).coerceIn(0f, 1f)
        return maxOf(kotlin.math.abs(a.red + dr * t - c.red), kotlin.math.abs(a.green + dg * t - c.green), kotlin.math.abs(a.blue + db * t - c.blue))
    }

    private fun onlyThemeColours(sign: String) {
        val map = compose.onNode(labelled(sign), useUnmergedTree = true).captureToImage().toPixelMap()
        var dark = 0
        for (x in 0 until map.width) for (y in 0 until map.height) {
            assertTrue("$sign has ${map[x, y]} at $x, $y", strange(map[x, y], Lit, Bg) < 0.03f)
            if (strange(map[x, y], Bg, Bg.copy(red = Bg.red + 0.01f)) < 0.05f) dark++
        }
        val part = dark.toFloat() / (map.width * map.height)
        assertTrue("$sign covers $part", part in 0.25f..0.85f)
    }

    @Test fun `the pause has only the colours of the theme`() { show { Recordings(true) }; onlyThemeColours("⏸") }
    @Test fun `and so has the play sign`() { show { Recordings(false) }; onlyThemeColours("▶") }

    @Test fun `play and pause stand in the same place of the button`() {
        show { Column { Recordings(true) } }
        val pause = compose.onNode(labelled("⏸"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val button = compose.onNode(labelled("⏸")).getUnclippedBoundsInRoot()
        assertEquals((button.left + button.right).value / 2, (pause.left + pause.right).value / 2, 0.6f)
        assertEquals((button.top + button.bottom).value / 2, (pause.top + pause.bottom).value / 2, 0.6f)
    }

    @Test fun `a sign inside a line is drawn too and is still read as text`() {
        show { SignText("удерживайте ▶ — в эфир", Modifier.testTag("line"), color = Lit) }
        compose.onNode(labelled("удерживайте ▶ — в эфир")).assertIsDisplayed()
        assertTrue("drawn", compose.onNodeWithTag(SIGN_TAG, useUnmergedTree = true).fetchSemanticsNode().size.width > 0)
    }

    @Test fun `a line without signs is as wide as it was`() {
        show { Column { Text("КОПИЯ", Modifier.testTag("plain")); SignText("КОПИЯ", Modifier.testTag("sign")) } }
        val plain = compose.onNodeWithTag("plain").getUnclippedBoundsInRoot()
        val sign = compose.onNodeWithTag("sign").getUnclippedBoundsInRoot()
        assertEquals(plain.right - plain.left, sign.right - sign.left)
        compose.onRoot().assertIsDisplayed()
    }
}
