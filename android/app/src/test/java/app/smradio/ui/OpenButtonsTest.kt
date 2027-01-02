package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The button of an open screen says that it is open; "the equalizer changes the sound" is another mark (D-215). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-port")
class OpenButtonsTest {
    @get:Rule val compose = createComposeRule()

    private var stack by mutableStateOf(BackStack())
    private val ui = PlayerUi(stationId = "s", stationName = "KDAY", isPlaying = true)
    private fun isOpen(name: String) = compose.onNodeWithText(name).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
    private fun press(name: String) { compose.onNodeWithText(name).performClick(); compose.waitForIdle() }

    @Composable private fun Upright(eqOn: Boolean) = MiniPlayer(
        ui = ui, recPlay = RecPlayState(), onRecSeek = {}, onRecStop = {}, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onOfficial = {},
        eqOn = eqOn, onEq = { stack = stack.toggle(Destination.Eq) }, rec = RecState(), onRec = {},
        bufferedSec = MutableStateFlow(0), sleepEnd = MutableStateFlow(null), debug = false, onLog = {},
        lyricsReady = true, lyricsSynced = true, onLyrics = { stack = stack.toggle(Destination.Lyrics) },
        eqOpen = Destination.Eq in stack.entries, lyricsOpen = Destination.Lyrics in stack.entries,
    )

    @Test fun `upright - EQ and the lyrics`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { Upright(eqOn = true) }
        for (name in listOf("EQ", "♪ ТЕКСТ")) {
            assertEquals("$name: the sound is changed, the screen is closed", false, isOpen(name))
            press(name)
            compose.mainClock.advanceTimeByFrame()
            assertEquals(name, true, isOpen(name))
            press(name)
            compose.mainClock.advanceTimeByFrame()
            assertEquals(name, false, isOpen(name))
            assertEquals(BackStack(), stack)
        }
    }

    @Test
    @Config(qualifiers = "ru-w832dp-h384dp-land")
    fun `turned - EQ, the recordings, the settings and the text`() {
        compose.mainClock.autoAdvance = false
        fun toggle(d: Destination): () -> Unit = { stack = stack.toggle(d) }
        compose.setContent {
            LandscapeShell(
                ui = ui, eqOn = false, rec = RecState(), onRec = {}, canBack = stack.canGoBack, onBack = {}, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {},
                onEq = toggle(Destination.Eq), onSettings = toggle(Destination.Settings), onCar = {}, onRecs = toggle(Destination.Recordings), onOfficial = {},
                onLyrics = toggle(Destination.Lyrics), lyricsReady = true, lyricsSynced = true, isOpen = { it in stack.entries },
            ) {}
        }
        for (name in listOf("EQ", "ЗАПИСИ", "НАСТРОЙКИ", "♪ ТЕКСТ")) {
            assertEquals(name, false, isOpen(name))
            press(name)
            compose.mainClock.advanceTimeByFrame()
            assertEquals(name, true, isOpen(name))
            press(name)
            compose.mainClock.advanceTimeByFrame()
            assertEquals(name, false, isOpen(name))
        }
    }
}
