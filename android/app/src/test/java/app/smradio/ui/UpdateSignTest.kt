package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import app.smradio.update.SignMoves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The floppy disk at the clock (D-231). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-xhdpi")
class UpdateSignTest {
    @get:Rule val compose = createComposeRule()

    private var drawn = 0
    private fun glyph(moves: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent { Box(Modifier.testTag("all")) { UpdateGlyph(24, moves, onDraw = { drawn++ }) } }
        compose.mainClock.advanceTimeByFrame()
        picture()
    }
    private fun picture() { compose.waitForIdle(); compose.onNodeWithTag("all").captureToImage() }

    @Test fun `at rest nothing is drawn again`() {
        glyph(moves = true)
        // over the movement
        repeat(30) { compose.mainClock.advanceTimeBy(100); picture() }
        val moved = drawn
        assertTrue("$moved", moved >= SignMoves.cycle.size)
        // to just before the end of the twelve seconds; a picture by itself draws nothing anew
        repeat(70) { compose.mainClock.advanceTimeBy(100); picture() }
        assertEquals("at rest", moved, drawn)
        repeat(15) { compose.mainClock.advanceTimeBy(100); picture() }
        assertTrue("and once more", drawn > moved)
    }

    @Test fun `after LATER it does not move at all`() {
        glyph(moves = false)
        val once = drawn
        repeat(30) { compose.mainClock.advanceTimeBy(500); picture() }
        assertEquals(once, drawn)
    }

    private fun show(cut: IntRect? = null, fontScale: Float = 1f, brand: Boolean = true, sign: Boolean = true, onPress: () -> Unit = {}) = compose.setContent {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalCameraRects provides listOfNotNull(cut),
            LocalUpdateSign provides if (sign) UpdateSign(false, onPress) else null,
        ) { Box(Modifier.fillMaxSize().background(Bg).testTag("all")) { WithClock(shown = true, brand = brand) {} } }
    }
    private fun at(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun `it stands left of the clock, on its line, and the name gives way`() {
        show()
        val sign = at("update-sign"); val clock = at("clock"); val brand = at("brand")
        assertTrue("$sign $clock", sign.right < clock.left && clock.left - sign.right < 10.dp)
        assertTrue("$brand $sign", brand.right < sign.left)
        assertTrue(sign.top > 0.dp && sign.bottom < clock.bottom)
    }

    @Test fun `the clock is where it is without it`() {
        show(sign = false)
        val alone = at("clock")
        compose.onAllNodesWithTag("update-sign").assertCountEquals(0)
        assertEquals(384f - 16f, alone.right.value, 0.6f)
    }

    @Test fun `not under the camera`() {
        val camera = IntRect(360, 0, 408, 54) // pixels, two in a dp
        show(camera)
        val sign = at("update-sign")
        assertTrue("$sign", sign.right <= 180.dp || sign.left >= 204.dp)
    }

    @Test fun `as big as a finger and read aloud`() {
        var pressed = 0
        show { pressed++ }
        compose.onNodeWithTag("update-press").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val press = at("update-press"); val sign = at("update-sign")
        assertTrue("$press $sign", press.left <= sign.left && press.right >= sign.right)
        compose.onNodeWithContentDescription("Доступно обновление").performClick()
        assertEquals(1, pressed)
    }

    @Test fun `on the side it stands by the battery and is pressed apart from the clock`() {
        val events = mutableListOf<String>()
        compose.setContent {
            CompositionLocalProvider(LocalUpdateSign provides UpdateSign(false) { events += "update" }) { Box(Modifier.testTag("all")) { BigClock(onPress = { events += "alarm" }) } }
        }
        compose.onNodeWithTag("update-press").assertWidthIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("landscape-clock", useUnmergedTree = true).performClick()
        assertEquals(listOf("update", "alarm"), events)
    }

    @Test fun `the room for it`() {
        val camera = HeaderFit.Cut(300, 0, 340, 50)
        assertEquals(454, SignSpot.left(500, 36, 32, 10, emptyList(), 60))
        assertEquals("beside the camera", 454, SignSpot.left(500, 36, 32, 10, listOf(camera), 60))
        assertEquals("the camera is in the way", 254, SignSpot.left(380, 36, 32, 10, listOf(camera), 60))
        assertEquals("a camera below", 334, SignSpot.left(380, 36, 32, 10, listOf(camera.copy(top = 70)), 60))
        assertNull(SignSpot.left(70, 36, 32, 10, emptyList(), 60))
    }

    @Test fun `not in the car, not by the alarm, not beside the words of a song`() {
        val home = BackStack()
        assertTrue(updateSignShown(home))
        assertTrue(updateSignShown(home.open(Destination.Settings)))
        for (d in listOf(Destination.Car, Destination.Alarm, Destination.Lyrics)) assertFalse("$d", updateSignShown(home.open(d)))
    }

    @Test fun `a picture for the eye`() {
        show(IntRect(360, 0, 408, 54))
        val dir = java.io.File("build/pictures").apply { mkdirs() }
        compose.onNodeWithTag("all").captureToImage().asAndroidBitmap().let { b -> java.io.File(dir, "update-sign.png").outputStream().use { android.graphics.Bitmap.createBitmap(b, 0, 0, b.width, 120).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
