package app.smradio.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The lyrics page in landscape, read like karaoke from 80-90 cm in the car (INBOX-5); portrait stays as it was. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w640dp-h340dp-land")
class LyricsLandscapeTest {
    @get:Rule val compose = createComposeRule()

    private val line = "Ти одна, душу загубила десь на хмарі"
    private val state = LyricsState(
        song = Song("KAZKA", "Нічна"),
        lyrics = Lyrics(lines = listOf(LrcLine(1_000, line), LrcLine(5_000, "Ти сама")), plain = null, instrumental = false),
    )

    private fun show(landscape: Boolean) = compose.setContent {
        LyricsScreen(
            state = state, offsetMs = 0, position = { 2_000 }, playing = { true }, landscape = landscape,
            onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {},
        )
    }

    private val tapHint = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(app.smradio.R.string.lyrics_tap_hint)

    private fun text(t: String): DpRect = compose.onNodeWithText(t, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun `the title and the song share one line, the song in bigger letters`() {
        show(landscape = true)
        val title = text("Текст песни")
        val song = text("KAZKA — Нічна")
        assertTrue("same line", song.top < title.bottom && song.bottom > title.top)
        assertTrue("after the title", song.left > title.right)
        assertTrue("bigger than the old 13 sp", song.bottom - song.top >= title.bottom - title.top - 8f.toDp())
    }

    @Test fun `the text stands further from the left edge`() {
        show(landscape = true)
        val width = compose.onRoot().getUnclippedBoundsInRoot().right
        val indent = text(line).left - text("Текст песни").left
        assertTrue("indent $indent of $width", indent >= width * 0.11f)
    }

    @Test fun `the controls show when the page opens`() {
        show(landscape = true)
        compose.onNodeWithText("−5").assertIsDisplayed()
        compose.onNodeWithText("⧉ КОПИЯ").assertIsDisplayed()
    }

    @Test fun `the hint over the text hides with the buttons`() {
        compose.mainClock.autoAdvance = false
        show(landscape = true)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(tapHint).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText("−5").assertDoesNotExist()
        compose.onNodeWithText(tapHint).assertDoesNotExist()
    }

    @Config(qualifiers = "w400dp-h800dp-port")
    @Test fun `portrait keeps the song under the title and the text at the edge`() {
        show(landscape = false)
        assertTrue(text("KAZKA — Нічна").top >= text("Текст песни").bottom - 1f.toDp())
        assertEquals(text("Текст песни").left.value, text(line).left.value, 3f)
    }

    private fun Float.toDp() = androidx.compose.ui.unit.Dp(this)
}
