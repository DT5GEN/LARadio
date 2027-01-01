package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.smradio.playback.OfflineOffer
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

/** On its side the clock takes the room the buttons leave; on a low screen it was cut off at the top. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w960dp-h960dp-mdpi")
class LandscapeClockTest {
    @get:Rule val compose = createComposeRule()

    private var size by mutableStateOf(DpSize(780.dp, 360.dp))
    private var letters by mutableStateOf(1f)
    private var back by mutableStateOf(false)
    /** the line "no network", which takes the height of a button more */
    private var offer by mutableStateOf(OfflineOffer.Offer.NONE)
    private var style by mutableStateOf(SegmentStyle.AMBER)

    private fun show() = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, letters), LocalPhoneState provides PhoneState(87), LocalSegments provides style) {
            Box(Modifier.requiredSize(size).testTag("phone")) {
                CompositionLocalProvider(LocalDensity provides Density(d.density * 0.85f, letters)) {
                    LandscapeShell(
                        ui = PlayerUi(stationId = "s", stationName = "Хіт ФМ", info = UiText.Raw("32K · MP3"), offer = offer), eqOn = false, rec = RecState(), onRec = {}, canBack = back, onBack = {},
                        onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {},
                    ) {}
                }
            }
        }
    }

    private fun boxes(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().map { Rect(it.positionInRoot.x, it.positionInRoot.y, it.positionInRoot.x + it.size.width, it.positionInRoot.y + it.size.height) }
    private fun said(what: String): List<Rect> = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher(what) { n ->
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == what } || n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith(what) }
    }, useUnmergedTree = true).fetchSemanticsNodes().map { Rect(it.positionInRoot.x, it.positionInRoot.y, it.positionInRoot.x + it.size.width, it.positionInRoot.y + it.size.height) }

    /** [bar]: the navigation panel of three buttons takes the side or, on a tablet-like one, the bottom: the room is so much lower. */
    private fun whole(high: Int, bar: Int = 0) {
        size = DpSize(780.dp, (high - bar).dp)
        compose.waitForIdle()
        val phone = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot
        // the letters stand 10 dp inside of the button
        val rec = said("● REC").first().top - 8.5f
        val name = "$high dp, bar $bar, letters $letters, back $back, offer $offer, $style"
        val clock = boxes("landscape-clock")
        // the margin of the column is not for the clock
        val top = phone.top + 5 - 0.5f
        // no room is left at all: then nothing is drawn rather than half of it
        if (rec - top - GAP < LEAST + 1) { assertTrue("$name: $clock", clock.all { it.top >= top }); return }
        assertEquals("$name: the time", 1, clock.size)
        for (b in clock + said("Батарея") + said("87%")) {
            assertTrue("$name: $b sticks out at the top", b.top >= top)
            assertTrue("$name: $b lies on the buttons at ${rec}", b.bottom <= rec + 0.5f)
            assertTrue("$name: $b is cut off at the side", b.right <= phone.right + 0.5f)
        }
        // 88:88 is at most 4.2 times as wide as high: in a lower box the digits are cut off
        assertTrue("$name: the digits are higher than their place ${clock[0]}", clock[0].width / clock[0].height <= 4.5f)
        val battery = said("Батарея")
        // beside "back" there may be no room for it at the side
        if (!back && rec - top - GAP >= 18) assertTrue("$name: the battery $battery, the button at $rec", battery.size == 1 && battery[0].height >= 7)
        assertTrue("$name: the time is read: ${clock[0]}", clock[0].height >= LEAST - 1)
    }

    @Test fun `the time is whole at every height`() {
        show()
        for (o in listOf(OfflineOffer.Offer.NONE, OfflineOffer.Offer.RECORDINGS)) for (b in listOf(false, true)) for (l in listOf(1f, 1.3f)) for (s in listOf(SegmentStyle.AMBER, SegmentStyle.OFF)) {
            offer = o; back = b; letters = l; style = s
            for (high in HEIGHTS) { whole(high); if (high - 24 >= HEIGHTS[0]) whole(high, bar = 24) }
        }
    }

    @Test fun `high enough, the battery is under the time as before`() {
        show()
        whole(384)
        assertTrue(said("Батарея").first().top > boxes("landscape-clock").first().bottom - 1)
    }

    private companion object {
        val HEIGHTS = listOf(300, 320, 340, 360, 411)
        /** pixels; lower digits are not read */
        const val LEAST = 9f
        /** before the first button */
        const val GAP = 4f
    }
}
