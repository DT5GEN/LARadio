package app.smradio.ui

import app.smradio.playback.OfflineOffer
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The player panel at the bottom of the portrait screen: what it says in each state, and where its buttons lead. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class MiniPlayerTest {
    @get:Rule val compose = createComposeRule()

    private val taps = mutableListOf<String>()

    private fun show(ui: PlayerUi, recPlay: RecPlayState = RecPlayState(), lyricsReady: Boolean = false) {
        // the level bars move for as long as the station plays: the clock is moved by hand
        compose.mainClock.autoAdvance = false
        content(ui, recPlay, lyricsReady)
        compose.mainClock.advanceTimeBy(500)
    }

    private fun content(ui: PlayerUi, recPlay: RecPlayState, lyricsReady: Boolean) = compose.setContent {
        MiniPlayer(
            ui = ui, recPlay = recPlay, onRecSeek = { taps += "seek" }, onRecStop = { taps += "radio" },
            onToggle = { taps += "toggle" }, onGoLive = null, onPrev = { taps += "prev" }, onNext = { taps += "next" },
            onOfficial = { taps += "official" }, eqOn = false, onEq = { taps += "eq" }, rec = RecState(), onRec = { taps += "rec" },
            bufferedSec = MutableStateFlow(0), sleepEnd = MutableStateFlow(null), debug = false, onLog = {},
            lyricsReady = lyricsReady, onLyrics = { taps += "lyrics" }, onOffer = { taps += "offer" },
        )
    }

    private fun nodes(text: String) = compose.onAllNodes(labelled(text, substring = true), useUnmergedTree = true)
    private fun has(text: String) = nodes(text).fetchSemanticsNodes().isNotEmpty()
    private fun tap(text: String) = nodes(text).onFirst().performClick()

    @Test fun `without a station it asks to pick one`() {
        show(PlayerUi())
        assertTrue(has("Выберите станцию"))
        assertFalse(has("▶"))
    }

    @Test fun `the buttons lead where they say`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106"))
        tap("⏮"); tap("▶"); tap("⏭")
        assertEquals(listOf("prev", "toggle", "next"), taps)
    }

    @Test fun `a station on the air says so and shows the song`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", track = "KAZKA — Нічна", isPlaying = true))
        assertTrue(has("POWER 106"))
        assertTrue(has("ON AIR"))
        assertTrue(has("KAZKA — Нічна"))
        assertTrue("pause while playing", has("⏸"))
    }

    @Test fun `listening from the buffer shows how far behind`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", isPlaying = true, behindSec = 135))
        assertTrue(has("ИЗ БУФЕРА −2:15"))
        assertFalse(has("ON AIR"))
    }

    @Test fun `paused far behind tells how to get back to the air`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", behindSec = 600))
        assertTrue(has("ПАУЗА −10:00"))
        assertTrue(has("удерживайте ▶"))
    }

    @Test fun `a station that fails offers its official player`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", failed = true))
        assertTrue(has("Станция недоступна"))
        tap("Официальный плеер")
        assertEquals(listOf("official"), taps)
    }

    @Test fun `the radio switched off shows OFF and turns back on with a tap`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", off = true))
        tap("OFF")
        assertEquals(listOf("toggle"), taps)
    }

    @Test fun `a saved song shows its time and the way back to the radio`() {
        show(PlayerUi(stationId = "rec:r", stationName = "KAZKA — Нічна", fromRecording = true), RecPlayState(id = "r", posMs = 65_000, durMs = 200_000))
        assertTrue(has("1:05"))
        assertTrue(has("3:20"))
        tap("РАДИО")
        assertEquals(listOf("radio"), taps)
    }

    @Test fun `found lyrics open from the panel`() {
        show(PlayerUi(stationId = "rec:r", stationName = "KAZKA — Нічна", fromRecording = true), RecPlayState(id = "r", durMs = 1_000), lyricsReady = true)
        tap("ТЕКСТ")
        assertEquals(listOf("lyrics"), taps)
    }

    // ---- no network (D-229)

    @Test fun `without the network the recordings are offered, with it the radio`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", offline = true, offer = OfflineOffer.Offer.RECORDINGS))
        assertTrue(has("Нет сети"))
        tap("ВКЛЮЧИТЬ ЗАПИСИ")
        assertEquals(listOf("offer"), taps)
    }

    @Test fun `the radio is offered when the network is back`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", offer = OfflineOffer.Offer.RADIO))
        assertTrue(has("Связь есть"))
        tap("К РАДИО")
        assertEquals(listOf("offer"), taps)
    }

    @Test fun `nothing is offered while all is well`() {
        show(PlayerUi(stationId = "s", stationName = "POWER 106", offline = true))
        assertFalse(has("ВКЛЮЧИТЬ ЗАПИСИ"))
    }
}
