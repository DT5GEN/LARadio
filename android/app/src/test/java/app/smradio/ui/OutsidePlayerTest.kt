package app.smradio.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderSkin
import app.smradio.skins.LoadedPhoto
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Outside the player no screen changes by a point: the pictures are those from before the player had keys (D-273). Upright
 * all above the panel is compared, on its side all but the keys and the lower display.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w1000dp-h1000dp-mdpi")
class OutsidePlayerTest {
    @get:Rule(order = 0) val zone = SameZone()
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private val home = BackStack()
    private val car = home.openCar()
    private val stacks = linkedMapOf(
        "home" to home, "genre" to home.open(Destination.Genre("rock")), "recordings" to home.open(Destination.Recordings), "lyrics" to home.open(Destination.Lyrics),
        "settings" to home.open(Destination.Settings), "equaliser" to home.open(Destination.Eq), "car" to car, "car text" to car.showCarText(true),
    )

    private fun photos() = (1..4).map { n ->
        val file = File(temp.root, "$n.png")
        file.outputStream().use { Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF204060.toInt() + n * 0x1C1408) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        LoadedPhoto(HeaderPhoto("Pier $n", "c$n", "u$n", "p$n", "Someone", "CC0"), file.path)
    }

    private fun boxes(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.width > 0 && it.height > 0 }

    private fun all(wide: Int, high: Int, letters: Float = 1f) {
        val lying = wide > high
        val app = AppScreens().apply { landscape = lying; scale = 0.85f }
        var screen by mutableStateOf("home")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply { orientation = if (lying) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT; screenWidthDp = wide; screenHeightDp = high }
            CompositionLocalProvider(
                LocalConfiguration provides config, LocalPhoneState provides PhoneState(87), LocalSegments provides SegmentStyle.AMBER, LocalNow provides { NOON },
                LocalDensity provides Density(1f, letters),
            ) {
                Box(Modifier.requiredSize(DpSize(wide.dp, high.dp)).testTag("phone")) {
                    val nav = stacks.getValue(screen)
                    key(screen, app.header) { WithClock(clockShown(lying), brand = brandShown(lying, nav), inHeader = headerClockShown(lying, nav)) { app.screens.getValue(screen)() } }
                }
            }
        }
        val wrong = ArrayList<String>()
        fun look(name: String) {
            compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
            val phone = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot
            fun area(l: Float, t: Float, r: Float, b: Float) = intArrayOf((l - phone.left).toInt() - 1, (t - phone.top).toInt() - 1, (r - phone.left).toInt() + 2, (b - phone.top).toInt() + 2)
            val skip = ArrayList<IntArray>()
            if (lying) { boxes("side-keys").forEach { skip += area(it.left, it.top, it.right, it.bottom) }; boxes("lower-display").forEach { skip += area(phone.left, it.top - 7, phone.right, phone.bottom) } }
            else boxes("display").forEach { skip += area(phone.left, it.top - 11, phone.right, phone.bottom) }
            // what stands on the panel has gone up with it: the glass to search with, the shifts of the lyrics
            val panel = skip.firstOrNull()?.get(1)
            if (!lying && panel != null) when (screen) { "recordings" -> skip += intArrayOf(wide - 76, panel - 76, wide, panel); "lyrics", "car text" -> skip += intArrayOf(0, panel - (110 * letters).toInt(), wide, panel) }
            // the weather and REC have gone from the top line of the car to the panel; where the line was too long for all, the word after them is whole now
            if (screen.startsWith("car") && !lying && skip.isNotEmpty()) skip += area(phone.left + 110, phone.top, phone.right - if (wide < 330 || letters > 1) 0 else 90, phone.top + 90)
            Golden.differs("out-${wide}x$high-${name.replace(' ', '-')}" + if (letters == 1f) "" else "-$letters", compose.onNodeWithTag("phone").captureToImage(), skip)?.let { wrong += it }
        }
        for (name in stacks.keys) { screen = name; look(name) }
        screen = "home"
        if (!lying) for (skin in listOf(HeaderSkin.COLLAGE, HeaderSkin.POLAROID)) {
            app.header = HeaderSkinUi(skin, shown = photos())
            // the photos are read by another thread
            repeat(40) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }
            look("home $skin")
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun `upright 320 x 640`() = all(320, 640)
    @Test fun `upright 360 x 780`() = all(360, 780)
    @Test fun `upright 360 x 780 with big letters`() = all(360, 780, 1.3f)
    @Test fun `upright 412 x 915`() = all(412, 915)
    @Test fun `on its side 640 x 320`() = all(640, 320)
    @Test fun `on its side 780 x 360`() = all(780, 360)
    @Test fun `on its side 780 x 360 with big letters`() = all(780, 360, 1.3f)
    @Test fun `on its side 915 x 412`() = all(915, 412)

    private companion object { const val NOON = 1_798_891_200_000L }
}
