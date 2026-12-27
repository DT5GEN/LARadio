package app.smradio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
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

/**
 * ▶ held: back to the live broadcast, held on: off. In the log of 23.12 (22:38:14 and 21:06:10) the radio was switched
 * off 1.5 s after it went live, while the stream was still connecting and nothing on the screen said so.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class HoldPlayTest {
    @get:Rule val compose = createComposeRule()

    private val done = mutableListOf<String>()
    private var ui by mutableStateOf(PlayerUi(stationId = "s", stationName = "POWER 106", behindSec = 743))

    private fun show(landscape: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val off = { done += "off"; ui = ui.copy(off = true, isPlaying = false, buffering = false, behindSec = 0) }
            val live = { done += "live"; ui = ui.copy(buffering = true, behindSec = 0) }
            if (landscape) LandscapeShell(
                ui = ui, eqOn = false, rec = RecState(), onRec = {}, canBack = false, onBack = {}, onToggle = { done += "tap" }, onGoLive = live,
                onPowerOff = off, onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {}, content = {},
            ) else MiniPlayer(
                ui = ui, recPlay = RecPlayState(), onRecSeek = {}, onRecStop = {}, onToggle = { done += "tap"; ui = ui.copy(off = false) }, onGoLive = live,
                onPowerOff = off, onPrev = {}, onNext = {}, onOfficial = {}, eqOn = false, onEq = {}, rec = RecState(), onRec = {},
                bufferedSec = MutableStateFlow(0), sleepEnd = MutableStateFlow(null), debug = false, onLog = {},
            )
        }
        pass(300)
    }

    /** the player reports a change from outside; the frame after the next one shows it */
    private fun become(next: PlayerUi) {
        compose.runOnIdle { ui = next }
        repeat(3) { compose.waitForIdle(); pass(50) }
    }

    private fun pass(ms: Long) = compose.mainClock.advanceTimeBy(ms)
    private fun has(text: String) = compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun press(label: String = "▶") = compose.onAllNodes(labelled(label), useUnmergedTree = true).onFirst().performTouchInput { down(center) }
    private fun release() = compose.onAllNodes(labelled("⏭"), useUnmergedTree = true).onFirst().performTouchInput { up() }

    @Test fun `held for a second it goes live and says what comes next`() {
        show()
        press()
        pass(900)
        assertEquals(emptyList<String>(), done)
        pass(200)
        assertEquals(listOf("live"), done)
        assertTrue(has("ПРЯМОЙ ЭФИР · держите дальше — ВЫКЛ"))
    }

    @Test fun `it does not switch off for three seconds after it went live`() {
        show()
        press()
        pass(1_100)
        pass(2_800)
        assertEquals(listOf("live"), done)
        pass(300)
        assertEquals(listOf("live", "off"), done)
        assertFalse(has("держите дальше"))
        assertTrue(has("РАДИО ВЫКЛ"))
    }

    @Test fun `let go in time - the radio stays on and the words go`() {
        show()
        press()
        pass(2_600)
        release()
        pass(5_000)
        assertEquals(listOf("live"), done)
        assertFalse(has("держите дальше"))
        assertFalse(has("РАДИО ВЫКЛ"))
    }

    @Test fun `on the air there is nothing to go back to - only the switching off`() {
        ui = ui.copy(isPlaying = true, behindSec = 0)
        show()
        press("⏸")
        pass(2_300)
        assertEquals(emptyList<String>(), done)
        assertFalse(has("держите дальше"))
        pass(400)
        assertEquals(listOf("off"), done)
        assertTrue(has("РАДИО ВЫКЛ"))
    }

    @Test fun `on the air a press a little too long is still a press`() {
        ui = ui.copy(isPlaying = true, behindSec = 0)
        show()
        press("⏸")
        pass(1_400)
        release()
        pass(100)
        assertEquals(listOf("tap"), done)
    }

    @Test fun `switched on again the words go, a radio put back after a restart never had them`() {
        ui = ui.copy(off = true, behindSec = 0)
        show()
        assertFalse(has("РАДИО ВЫКЛ"))
        become(ui.copy(off = false, behindSec = 743))
        press()
        pass(4_300)
        release()
        assertTrue(has("РАДИО ВЫКЛ"))
        become(ui.copy(off = false, isPlaying = true))
        assertFalse(has("РАДИО ВЫКЛ"))
    }

    @Test
    @Config(qualifiers = "ru-w891dp-h411dp-land")
    fun `the same on the side`() {
        show(landscape = true)
        press()
        pass(1_100)
        assertTrue(has("ПРЯМОЙ ЭФИР · держите дальше — ВЫКЛ"))
        pass(3_100)
        assertEquals(listOf("live", "off"), done)
        assertTrue(has("РАДИО ВЫКЛ"))
    }
}
