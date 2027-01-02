package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import app.smradio.data.Catalog
import app.smradio.playback.rec.RecState
import app.smradio.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The line under the landscape screens: the station takes what it needs, the song all the rest, the time of the recording stands at the edge of the list. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w832dp-h384dp-land")
class StatusLineTest {
    @get:Rule val compose = createComposeRule()

    private var ui by mutableStateOf(PlayerUi(stationId = "s", stationName = "Жаңа MIX", track = "KAZKA - Plakala", info = UiText.Raw("320K · MP3 · ВЫС"), isPlaying = true))
    private var rec by mutableStateOf(RecState(recording = true, seconds = 101, title = "KAZKA - Plakala"))

    private fun shell(weather: Boolean = true) = compose.setContent {
        LandscapeShell(
            ui = ui, eqOn = false, rec = rec, onRec = {}, canBack = false, onBack = {}, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {},
            onOfficial = {}, lyricsReady = true, lyricsSynced = true, weather = if (weather) ({ Box(Modifier) }) else null,
        ) { Box(Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("list")) }
    }

    private fun text(t: String): DpRect = compose.onNodeWithText(t, substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private val list get() = compose.onNodeWithTag("list").getUnclippedBoundsInRoot()
    private val time get() = compose.onNodeWithText("● 1:41", useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun `with a short name the long song is seen whole`() {
        shell()
        val song = text("KAZKA")
        assertTrue("$song before $time", song.right <= time.left)
        assertTrue("right after the marks", song.left - compose.onNodeWithText("ТЕКСТ", substring = true).getUnclippedBoundsInRoot().right < 20.dp)
    }

    @Test fun `the time of the recording ends where the list does, whatever the song is and with no weather too`() {
        shell(weather = false)
        assertEquals(list.right.value, time.right.value, 1f)
        val was = time
        compose.runOnIdle { rec = rec.copy(title = "A"); ui = ui.copy(track = "A") }
        compose.waitForIdle()
        assertEquals("it does not jump", was.left to was.right, time.left to time.right)
        compose.runOnIdle { rec = RecState(); ui = ui.copy(isPlaying = false, failed = true) }
        compose.waitForIdle()
        assertEquals(list.right.value, text("Официальный").right.value, 1f)
    }

    @Test fun `both long - the name has two fifths of the room`() {
        ui = ui.copy(stationName = "A station with a name longer than any line of a phone could ever be, and on it goes")
        rec = rec.copy(title = "A song with a name longer than any line of a phone could ever be, and on it goes, and on")
        shell()
        val name = text("A station")
        val live = text("ON AIR")
        val shown = live.left - 8.dp - name.left
        val room = time.left + 4.dp - name.left - (text("A song").left - live.left + 8.dp)
        assertEquals((room * 0.4f).value, shown.value, 3f)
        assertTrue("both run", name.width > shown)
    }

    @Test fun `how the room is shared`() {
        assertEquals("both fit", 100, LineShare.name(500, 100, 200))
        assertEquals("a long name beside a short song", 400, LineShare.name(500, 900, 100))
        assertEquals("a short name beside a long song", 100, LineShare.name(500, 100, 900))
        assertEquals("both long", 200, LineShare.name(500, 900, 900))
        assertEquals("no room", 0, LineShare.name(0, 900, 900))
    }

    @Test fun `in the car the song has the rest of the line too`() {
        compose.setContent {
            CarScreen(
                catalog = Catalog(), favorites = emptySet(), ui = ui, regions = emptyList(), regionId = "la", onRegion = {}, onPlay = { _, _ -> }, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {},
                onExit = {}, landscape = true, rec = rec, onRec = {}, onRecs = {},
            )
        }
        val song = text("KAZKA")
        assertTrue("$song", song.right <= 832.dp * 2 / 3 - 13.dp)
        assertEquals(text("Жаңа MIX").right.value, song.left.value, 1f)
    }
}
