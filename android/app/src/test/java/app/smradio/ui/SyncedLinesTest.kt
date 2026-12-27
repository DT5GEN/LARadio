package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.smradio.lyrics.LrcLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The text follows the song in one smooth movement upwards. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w640dp-h400dp-land")
class SyncedLinesTest {
    @get:Rule val compose = createComposeRule()

    // every third line is long and wraps
    private val lines = List(40) { LrcLine(it * 4_000L, if (it % 3 == 0) "Line $it goes on and on with many words until it has to wrap" else "Line $it") }
    private var position by mutableStateOf(0L)

    private fun show(zoom: Float = 1f) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.size(360.dp, 340.dp)) {
                SyncedLines(lines, position, now = 1_000_000L, Modifier.fillMaxSize(), overrides = emptyMap(), busy = emptySet(), plain = false, zoom = zoom) {}
            }
        }
        run(1_000)
    }

    /** one frame with its layout: a long step of the test clock lays the page out only once, at its end */
    private fun frame() {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun run(ms: Int) = repeat(ms / 16) { frame() }

    private fun top(i: Int) = compose.onNodeWithText(lines[i].text).getUnclippedBoundsInRoot().top.value

    private fun go(i: Int) = compose.runOnIdle { position = i * 4_000L }

    /** where line [i] stands in every frame of the next [ms] */
    private fun frames(i: Int, ms: Int = 900) = List(ms / 16) { frame(); top(i) }

    @Test fun `on the next line the text only moves up`() {
        show()
        go(10)
        run(2_000)
        for (next in 11..16) {
            go(next)
            // a line below both: neither lit nor going out, so only the scrolling moves it
            val way = listOf(top(next + 2)) + frames(next + 2)
            for ((a, b) in way.zipWithNext()) assertTrue("line $next went back down: $a to $b in $way", b <= a + 0.6f)
            assertTrue("line $next moved", way.last() < way.first() - 10f)
        }
    }

    @Test fun `lighting a line does not change the place of the others`() {
        show()
        // at the start of the song there is nothing to scroll yet: line 1 comes after line 0
        go(0)
        run(1_000)
        val before = (2..5).map(::top)
        go(1)
        run(1_000)
        val after = (2..5).map(::top)
        assertEquals(before.first() - after.first(), before.last() - after.last(), 0.6f)
        assertEquals(before, after)
    }

    @Test fun `bigger lines keep their places too`() {
        show(zoom = 1.18f)
        go(0)
        run(1_000)
        val before = (2..5).map(::top)
        go(1)
        run(1_000)
        assertEquals(before, (2..5).map(::top))
    }

    @Test fun `the sung line always stands at the same height`() {
        show()
        val stops = (7..17).filter { it % 3 != 0 }.map { go(it); run(1_500); centre(it) }
        for (s in stops) assertEquals("$stops", stops.first(), s, 1.5f)
    }

    @Test fun `a long lit line fits the width`() {
        show()
        go(9)
        run(1_500)
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(lines[9].text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
        assertTrue("${out.single().size}", out.single().size.width * 21f / 17f <= 361f)
        assertTrue("it wraps", out.single().lineCount >= 2)
    }

    @Test fun `a line far away is reached too`() {
        show()
        go(30)
        run(3_000)
        assertTrue(top(30) in 0f..200f)
    }

    /** of a line of one row */
    private fun centre(i: Int): Float {
        val b = compose.onNodeWithText(lines[i].text).getUnclippedBoundsInRoot()
        return (b.top.value + b.bottom.value) / 2
    }
}
