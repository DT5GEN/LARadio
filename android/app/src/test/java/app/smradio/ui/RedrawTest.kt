package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.playback.dsp.SoundLevels
import app.smradio.playback.dsp.SpectrumBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What moves all the time redraws itself only: the whole screen around it was drawn anew with every frame. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class RedrawTest {
    @get:Rule val compose = createComposeRule()

    /** how many times the screen around [moving] is drawn while it moves for [ms]; its pictures must differ */
    private fun around(ms: Long, change: () -> Unit = {}, moving: @Composable () -> Unit): Int {
        var drawn = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { Box(Modifier.fillMaxSize().testTag("all").drawBehind { drawn++ }) { moving() } }
        fun picture() = compose.onNodeWithTag("all").captureToImage().let { i -> IntArray(i.width * i.height).also { i.readPixels(it) } }
        repeat(5) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        val before = picture()
        drawn = 0
        change()
        repeat(6) { compose.mainClock.advanceTimeBy(ms / 6); compose.waitForIdle(); picture() }
        assertTrue("it moves", !before.contentEquals(picture()))
        return drawn
    }

    @Test fun `the equaliser does not redraw the screen`() {
        fun sounds(db: Float) { SpectrumBus.levels = SoundLevels { _, _, into -> into.fill(db); 0L } }
        sounds(30f)
        assertEquals(0, around(500, { sounds(8f) }) { SegmentBars(active = true, modifier = Modifier.size(200.dp, 56.dp)) })
    }

    @Test fun `a running line does not redraw the screen`() =
        assertEquals(0, around(6_000) { MarqueeText("A rather long name of a song that does not fit", androidx.compose.ui.graphics.Color.White, 16.sp, Modifier.width(80.dp)) })
}
