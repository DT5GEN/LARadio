package app.smradio.ui

import android.graphics.Bitmap
import android.graphics.Color.blue
import android.graphics.Color.green
import android.graphics.Color.red
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The green light under the segment digits belongs to the digits, not to the effect of the screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class SegmentLightTest {
    @get:Rule val compose = createComposeRule()

    private val usual = CrtFx.level
    @After fun back() { CrtFx.level = usual }

    @Composable private fun Digits() = CompositionLocalProvider(LocalSegments provides SegmentStyle.AMBER) {
        Column(Modifier.background(Bg).testTag("digits").padding(20.dp)) {
            SegmentNumber("11:11", 40.sp, big = true) {}
            SegmentNumber("102.7", 16.sp) {}
            Segments("11", 38.sp, Sand, SegmentStyle.Light(ghost = 0.12f, glow = 0.45f), under = SegmentStyle.UNDER_BIG)
            Segments("11:11", 12.sp, Sand, SegmentStyle.light(false), under = SegmentStyle.UNDER_LINE)
        }
    }

    private fun picture(): Bitmap = compose.onNodeWithTag("digits").captureToImage().asAndroidBitmap()

    /** the points of a green light, not of the amber digits or of the background */
    private fun Bitmap.lit(): Int = (0 until height).sumOf { y -> (0 until width).count { x -> getPixel(x, y).let { green(it) > red(it) + 12 && green(it) > blue(it) + 12 } } }

    // the shader of the levels 2 and 3 is not for the graphics of the tests: before Android 13 they are drawn without it
    @Config(sdk = [32])
    @Test fun `the digits are lit from below at every level of the effect`() {
        var level by mutableStateOf(1)
        CrtFx.level = 1
        compose.setContent { CrtFx.level = level; RetroTheme { Digits() } }
        val with = picture().lit()
        assertTrue("lit: $with", with > 500)
        for (l in listOf(0, 2, 3)) {
            compose.runOnIdle { level = l }
            compose.waitForIdle()
            val now = picture().lit()
            assertTrue("level $l: $now of $with", now > with * 0.6f)
        }
    }

    @Test fun `with the effect off the digits are the same to a pixel`() {
        var on by mutableStateOf(true)
        CrtFx.level = 1
        compose.setContent {
            RetroTheme { ProvideTextStyle(LocalTextStyle.current.let { if (on) it else it.copy(shadow = null) }) { Digits() } }
        }
        val with = picture()
        on = false
        compose.waitForIdle()
        assertTrue(with.sameAs(picture()))
    }
}
