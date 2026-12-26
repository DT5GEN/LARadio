package app.smradio.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The buttons next to the "Записи" title are read whole, also on a narrow phone. */
@RunWith(RobolectricTestRunner::class)
// real fonts: the default stand-in measures every text wrong
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp")
class RecordingsHeaderTest {
    @get:Rule val compose = createComposeRule()

    private val recs = (1..196).map { Recording("$it", "file:///$it.mp3", "$it.mp3", "Song $it", "Artist", "s", "Station", emptyList(), 1, 10, 200) }

    private fun show() = compose.setContent {
        RecordingsScreen(
            recs = recs, genres = emptyList(), play = RecPlayState(), landscape = false, onBack = {},
            onPlay = { _, _ -> }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {},
            onSchedule = {}, onLyrics = {}, shuffle = false, onShuffle = {},
        )
    }

    private fun layout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode()
            .config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single()
    }

    private fun box(text: String): DpRect = compose.onNodeWithText(text, substring = true).getUnclippedBoundsInRoot()

    private fun check() {
        show()
        val width = compose.onRoot().getUnclippedBoundsInRoot().right
        val chips = listOf("МИКС", "ТЕКСТЫ", "РАСПИСАНИЕ")
        for (c in chips) {
            val l = layout(c)
            assertTrue("$c is cut: ${l.size.width} of ${l.multiParagraph.intrinsics.maxIntrinsicWidth}", l.size.width >= kotlin.math.ceil(l.multiParagraph.intrinsics.maxIntrinsicWidth) - 0.5f)
            assertTrue("$c is on the screen", box(c).left >= 0.dp && box(c).right <= width)
        }
        for ((a, b) in chips.map(::box).zipWithNext()) assertTrue("no overlap", a.right <= b.left || a.bottom <= b.top)
        assertTrue("the count is not covered", box("196").right <= box("МИКС").left || box("196").bottom <= box("МИКС").top)
        // the buttons have a line of their own under the title line, from the left edge
        assertTrue("under the title", box("МИКС").top >= box("Записи").bottom)
        assertEquals("from the edge", 12f, box("МИКС").left.value, 1f)
    }

    @Test fun `on this phone every button is read whole`() = check()

    @Config(qualifiers = "ru-w360dp-h740dp")
    @Test fun `on a narrow phone every button is read whole`() = check()
}
