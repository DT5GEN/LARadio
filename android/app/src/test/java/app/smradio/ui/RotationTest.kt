package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import app.smradio.playback.rec.RecState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The first frame after the phone is turned may give the page no room at all. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w832dp-h384dp-land")
class RotationTest {
    @get:Rule val compose = createComposeRule()

    private val lyrics = LyricsState(
        song = Song("KAZKA", "Нічна"),
        lyrics = Lyrics(lines = List(20) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false),
    )

    @Composable private fun Page(landscape: Boolean) = LyricsScreen(
        state = lyrics, offsetMs = 0, position = { 20_000 }, playing = { true }, landscape = landscape,
        onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {},
    )

    @Composable private fun Shell(canBack: Boolean) = LandscapeShell(
        ui = PlayerUi(stationId = "s", stationName = "Хіт ФМ"), eqOn = false, rec = RecState(), onRec = {}, canBack = canBack, onBack = {},
        onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {},
    ) { Page(landscape = true) }

    private fun small(width: Dp, height: Dp, canBack: Boolean) {
        compose.setContent { Box(Modifier.requiredSize(width, height)) { Shell(canBack) } }
        compose.waitForIdle()
    }

    @Test fun `no room at all with back`() = small(0.dp, 0.dp, canBack = true)
    @Test fun `no room at all without back`() = small(0.dp, 0.dp, canBack = false)
    @Test fun `almost no room with back`() = small(4.dp, 4.dp, canBack = true)
    @Test fun `almost no room without back`() = small(4.dp, 4.dp, canBack = false)
    @Test fun `no width with back`() = small(0.dp, 300.dp, canBack = true)
    @Test fun `no height with back`() = small(800.dp, 0.dp, canBack = true)

    @Test fun `the lyrics page survives the turn to landscape and back`() {
        var landscape by mutableStateOf(false)
        var room by mutableStateOf(true)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            Box(if (room) Modifier.fillMaxSize() else Modifier.size(0.dp)) { if (landscape) Shell(canBack = true) else Page(landscape = false) }
        }
        compose.onNodeWithText("Текст песни").assertIsDisplayed()
        repeat(3) {
            landscape = true
            room = false
            restoration.emulateSavedInstanceStateRestore()
            room = true
            compose.waitForIdle()
            compose.onNodeWithText("НАЗАД", substring = true).assertIsDisplayed()
            compose.onNodeWithText("KAZKA — Нічна").assertIsDisplayed()
            landscape = false
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Текст песни").assertIsDisplayed()
        }
    }
}
