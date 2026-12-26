package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.display.DisplayPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The hearts: red as the phone shows them, or in the colour of the interface. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-xhdpi")
class HeartTest {
    @get:Rule val compose = createComposeRule()
    private var look by mutableStateOf(HeartLook.RED)
    private val station = Station("s", "Станция", streams = listOf(Stream("http://x")))

    @After fun green() { ThemePalette.current = UiPalette.GREEN }

    private fun show() = compose.setContent {
        CompositionLocalProvider(LocalHearts provides look) {
            Column(Modifier.background(Bg)) {
                StationRow(station, false, true, {}, {}, {})
                StationRow(station, false, false, {}, {}, {}, far = true)
                LikedText(true, "Venice", Color.White, TextStyle(fontSize = 20.sp))
            }
        }
    }

    private fun Bitmap.count(c: Color): Int { var n = 0; for (x in 0 until width) for (y in 0 until height) if (getPixel(x, y) == c.toArgb()) n++; return n }

    @Test fun `in the colour of every theme, in the same place, the empty one as before`() {
        show()
        for (p in UiPalette.entries) {
            compose.runOnIdle { ThemePalette.current = p; look = HeartLook.RED }
            compose.waitForIdle()
            assertEquals("$p: the letter", 0, compose.onAllNodesWithTag(HEART_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
            val letters = compose.onAllNodesWithText("♥", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
            val hollow = compose.onNodeWithText("♡", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("$p", compose.onRoot().captureToImage().asAndroidBitmap().count(Lit) < 50)
            compose.runOnIdle { look = HeartLook.THEME }
            compose.waitForIdle()
            assertEquals("$p: the station and the photo", 2, compose.onAllNodesWithTag(HEART_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
            assertEquals(letters, compose.onAllNodesWithText("♥", useUnmergedTree = true)[0].getUnclippedBoundsInRoot())
            assertEquals(hollow, compose.onNodeWithText("♡", useUnmergedTree = true).getUnclippedBoundsInRoot())
            assertTrue("$p: filled", compose.onRoot().captureToImage().asAndroidBitmap().count(Lit) > 900)
        }
    }

    @Test fun `what is chosen is there after a restart`() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals(HeartLook.RED, DisplayPrefs(context).hearts)
        assertEquals(DialLight.AMBER, DisplayPrefs(context).dial)
        DisplayPrefs(context).hearts = HeartLook.THEME
        DisplayPrefs(context).dial = DialLight.GREEN
        assertEquals(HeartLook.THEME, DisplayPrefs(context).hearts)
        assertEquals(DialLight.GREEN, DisplayPrefs(context).dial)
        assertFalse(HeartLook.of("?") == HeartLook.THEME)
    }
}
