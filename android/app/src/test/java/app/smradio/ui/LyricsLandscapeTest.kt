package app.smradio.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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

    private val offsets = mutableListOf<Long>()

    private fun show(landscape: Boolean) = compose.setContent {
        LyricsScreen(
            state = state, offsetMs = 0, position = { 2_000 }, playing = { true }, landscape = landscape,
            onShift = {}, onSetOffset = { offsets += it }, onRetry = {}, onBack = {},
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

    /** the page is open and its controls have gone (their dust too) */
    private fun showHidden() {
        compose.mainClock.autoAdvance = false
        show(landscape = true)
        compose.mainClock.advanceTimeBy(7_000)
        gone("−5")
        gone("⧉ КОПИЯ")
    }

    private fun gone(t: String) = compose.onNodeWithText(t).assertDoesNotExist()

    @Test fun `the title hides with the buttons and the song moves to its place`() {
        compose.mainClock.autoAdvance = false
        show(landscape = true)
        compose.mainClock.advanceTimeBy(500)
        val left = text("Текст песни").left
        val top = text(line).top
        compose.mainClock.advanceTimeBy(7_000)
        gone("Текст песни")
        assertEquals(left.value, text("KAZKA — Нічна").left.value, 1.5f)
        assertEquals("the text stays where it was", top.value, text(line).top.value, 0.5f)
    }

    @Test fun `a tap on a line sets the timing at once and shows only the timing row`() {
        showHidden()
        val top = text("Ти сама").top
        compose.onNodeWithText("Ти сама").performClick()
        compose.mainClock.advanceTimeBy(600)
        // the position runs on by the real clock between its updates, hence the tolerance
        assertEquals(1, offsets.size)
        assertEquals(3_000f, offsets[0].toFloat(), 400f)
        compose.onNodeWithText("−5").assertIsDisplayed()
        gone("⧉ КОПИЯ")
        gone("Текст песни")
        assertEquals("the line stays under the finger", top.value, text("Ти сама").top.value, 0.5f)
        compose.mainClock.advanceTimeBy(5_000)
        gone("−5")
    }

    @Test fun `the timing buttons keep their row`() {
        showHidden()
        compose.onNodeWithText("Ти сама").performClick()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithText("−5").performClick()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithText("−5").assertIsDisplayed()
        gone("⧉ КОПИЯ")
    }

    @Test fun `scrolling shows everything and does not touch the timing`() {
        showHidden()
        compose.onNodeWithText("Ти сама").performTouchInput { swipeUp(startY = centerY, endY = centerY - 300f) }
        compose.mainClock.advanceTimeBy(600)
        for (t in listOf("−5", "⧉ КОПИЯ", "Текст песни")) compose.onNodeWithText(t).assertIsDisplayed()
        assertEquals(emptyList<Long>(), offsets)
        compose.mainClock.advanceTimeBy(7_000)
        gone("⧉ КОПИЯ")
    }

    @Config(qualifiers = "w400dp-h800dp-port")
    @Test fun `portrait keeps the song under the title and the text at the edge`() {
        show(landscape = false)
        assertTrue(text("KAZKA — Нічна").top >= text("Текст песни").bottom - 1f.toDp())
        assertEquals(text("Текст песни").left.value, text(line).left.value, 3f)
    }

    private fun Float.toDp() = androidx.compose.ui.unit.Dp(this)
}
