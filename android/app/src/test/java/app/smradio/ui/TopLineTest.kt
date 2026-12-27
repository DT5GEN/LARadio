package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar
import kotlin.math.abs

/**
 * The line of the clock is one line: every sign and every number in it begins and ends at the same pixels, whatever the
 * digits are made of. Looked at in the drawn picture, not in the frames of the elements.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-450dpi")
class TopLineTest {
    @get:Rule val compose = createComposeRule()

    private val dpi = 450f / 160
    private val middle = IntRect(515, 0, 565, 76)
    private var phone by mutableStateOf(PhoneState(battery = 88, net = Net.MOBILE, gps = true))
    private var brand by mutableStateOf(true)
    private var home by mutableStateOf(false)
    private var level = 0
    /** 20:08: a digit with every edge. On a segment display "1", "4" and "7" have no segment at the bottom, and at 17:11 the whole clock is two pixels shorter. */
    private val evening = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 27, 20, 8, 0) }.timeInMillis
    private val said = mutableListOf<String>()

    // no scan lines and no glow of the theme over the pixels that are measured
    @Before fun still() { level = CrtFx.level; CrtFx.level = 0 }
    @After fun back() { CrtFx.level = level }

    private fun show(style: SegmentStyle = SegmentStyle.OFF, fontScale: Float = 1f, cut: IntRect? = middle, home: Boolean = false) {
        this.home = home
        if (home) brand = false
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalSegments provides style, LocalCameraRects provides listOfNotNull(cut), LocalPhoneState provides phone, LocalNow provides { evening },
            ) {
                RetroTheme { Box(Modifier.fillMaxSize().background(Bg).testTag("all")) { WithClock(shown = true, brand = brand, onBrand = { said += "home" }) { if (this@TopLineTest.home) HomeHeader({}, {}, {}) } } }
            }
        }
    }

    private fun picture(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
    private fun shown(what: SemanticsMatcher) = compose.onAllNodes(what and hasAnyAncestor(hasTestTag("clock")), useUnmergedTree = true).onFirst().getUnclippedBoundsInRoot()
    private fun columns(what: SemanticsMatcher): IntRange = shown(what).let { (it.left.value * dpi).toInt() - 1..(it.right.value * dpi).toInt() + 1 }
    private fun time() = columns(hasTestTag("clock-time"))
    private fun percent() = columns(hasText("${phone.battery}%"))

    private fun Int.isNear(c: Color): Boolean {
        val a = c.toArgb()
        return listOf(16, 8, 0).all { abs((this shr it and 255) - (a shr it and 255)) < 60 }
    }

    /** amber dimmed by its own glow is not red */
    private fun Int.isRed(): Boolean = (this shr 16 and 255) > 150 && (this shr 8 and 255) < (this shr 16 and 255) * 0.5f

    /** The first and the last row of [c] in these [xs]. */
    private fun Bitmap.rows(xs: IntRange, c: Color, down: Int = 40): IntRange {
        val ys = (0 until (down * dpi).toInt()).filter { y -> xs.any { x -> x in 0 until width && getPixel(x, y).isNear(c) } }
        return ys.first()..ys.last()
    }

    private fun digits(style: SegmentStyle) = if (style == SegmentStyle.OFF) Sand else Color(style.argb)

    /** [whole]: with the percent; there may be no room for it beside the camera */
    private fun oneLine(style: SegmentStyle, fontScale: Float = 1f, whole: Boolean = true) {
        show(style, fontScale)
        val p = picture()
        val rows = mapOf(
            "navigation" to p.rows(columns(hasContentDescription("Навигация включена")), Sand), "network" to p.rows(columns(hasContentDescription("Мобильная сеть")), Sand),
            "time" to p.rows(time(), digits(style)), "battery" to p.rows(columns(hasContentDescription("Батарея")), Sand),
        ) + if (whole) mapOf("percent" to p.rows(percent(), digits(style))) else emptyMap()
        val line = rows.getValue("battery")
        for ((name, r) in rows) {
            assertTrue("$name $r, the line is $line", abs(r.first - line.first) <= 1 && abs(r.last - line.last) <= 1)
        }
        // it was 27 pixels, and is asked to be 15-20 % higher on this screen
        assertEquals("$line", 32 * fontScale, line.last - line.first + 1f, 1.1f)
    }

    @Test fun `all of them are as high and stand level, dots`() = oneLine(SegmentStyle.OFF)
    @Test fun `all of them are as high and stand level, segments`() = oneLine(SegmentStyle.AMBER)
    @Test fun `the segments of another colour too`() = oneLine(SegmentStyle.BLUE)
    @Test fun `with big letters the line grows and stays one line`() = oneLine(SegmentStyle.OFF, 1.3f)
    @Test fun `with big letters and segments too`() = oneLine(SegmentStyle.AMBER, 1.3f, whole = false)

    /** Samsung saves the battery with fewer pixels: 720 across and 300 to the inch. */
    @Test @Config(qualifiers = "ru-w384dp-h832dp-300dpi")
    fun `with few pixels the line is even, the signs do not run together and the name is whole`() {
        show(SegmentStyle.AMBER, cut = IntRect(343, 0, 377, 50))
        val p = picture()
        val scale = 300f / 160
        fun box(what: SemanticsMatcher) = shown(what).let { (it.left.value * scale).toInt() - 1..(it.right.value * scale).toInt() + 1 }
        val rows = listOf(hasContentDescription("Навигация включена"), hasContentDescription("Мобильная сеть"), hasContentDescription("Батарея")).map { p.rows(box(it), Sand, down = 24) }
        assertEquals("$rows", 1, rows.toSet().size)
        assertEquals(21, rows[0].last - rows[0].first + 1)
        assertEquals(Glyph.SATELLITE_LOW, Glyph.satellite(21))
        assertEquals("where there are pixels for the fine one it stays", Glyph.SATELLITE, Glyph.satellite(27))
        val name = name()
        compose.onNodeWithTag("brand").assertExists()
        assertTrue("$name", name.right.value * scale <= 343 && name.width.value > 130)
        assertTrue(compose.onAllNodes(hasText("88%")).fetchSemanticsNodes().isNotEmpty())
    }

    /** Which of the five are drawn in red. */
    private fun red(p: Bitmap): Set<String> {
        val all = mapOf(
            "navigation" to columns(hasContentDescription("Навигация включена")), "network" to columns(hasContentDescription("Wi-Fi")),
            "time" to time(), "battery" to columns(hasContentDescription("Батарея")), "percent" to percent(),
        )
        return all.filterValues { xs -> (0 until (40 * dpi).toInt()).any { y -> xs.any { x -> x < p.width && p.getPixel(x, y).isRed() } } }.keys
    }

    private fun low(style: SegmentStyle) {
        phone = phone.copy(battery = 9, net = Net.WIFI)
        show(style)
        assertEquals(setOf("battery", "percent"), red(picture()))
        compose.runOnIdle { phone = phone.copy(battery = 87) }
        compose.waitForIdle()
        assertEquals(emptySet<String>(), red(picture()))
    }

    @Test fun `only the battery and its percent get red`() = low(SegmentStyle.OFF)
    @Test fun `only the battery and its percent get red, segments`() = low(SegmentStyle.AMBER)

    @Test fun `no network is told in amber too`() {
        phone = phone.copy(net = Net.NONE, battery = 9)
        show()
        val xs = columns(hasContentDescription("Нет сети"))
        val p = picture()
        assertTrue((0 until 100).none { y -> xs.any { x -> p.getPixel(x, y).isRed() } })
        p.rows(xs, Sand)
    }

    @Test fun `the gaps between the signs are the same`() {
        show(SegmentStyle.OFF)
        val p = picture()
        val at = listOf(hasContentDescription("Навигация включена"), hasContentDescription("Мобильная сеть"), hasTestTag("clock-time"), hasContentDescription("Батарея"), hasText("88%")).map { what ->
            val xs = columns(what).filter { x -> x < p.width && (0 until 110).any { y -> p.getPixel(x, y).isNear(Sand) } }
            xs.first()..xs.last()
        }
        val gaps = at.zipWithNext { a, b -> b.first - a.last - 1 }
        assertTrue("$gaps", gaps.max() - gaps.min() <= 4)
    }

    private fun homeStays(style: SegmentStyle, fontScale: Float, title: Float) {
        show(style, fontScale, home = true)
        assertEquals(title, compose.onNodeWithText("Santa Monica Radio").getUnclippedBoundsInRoot().top.value, 0.8f)
        val line = picture().rows(time(), digits(style))
        // the letters of the tagline end where the digits do
        val tagline = picture().rows((16 * dpi).toInt()..(60 * dpi).toInt(), Sand)
        assertTrue("$tagline and $line", abs(tagline.last - line.last) <= 2)
    }

    @Test fun `the home screen stays where it was`() = homeStays(SegmentStyle.OFF, 1f, 30.6f)
    @Test fun `the home screen stays where it was, big letters`() = homeStays(SegmentStyle.OFF, 1.3f, 39.1f)

    // --- SANTA MONICA RADIO at the left

    private fun name() = compose.onNodeWithTag("brand").getUnclippedBoundsInRoot()

    private fun place(p: Bitmap, right: Int) = p.rows((16 * dpi).toInt()..right, Sand)

    @Test fun `the name and the line of the home screen are the same letters at the same place, left of the camera`() {
        show(SegmentStyle.AMBER)
        val p = picture()
        val line = p.rows(columns(hasContentDescription("Батарея")), Sand)
        val letters = place(p, (170 * dpi).toInt())
        val name = name()
        assertTrue("$letters, the line is $line", abs(letters.last - line.last) <= 1)
        assertEquals(16f, name.left.value, 0.5f)
        assertTrue("$name", name.right.value * dpi <= middle.left)
        assertTrue("as big as fits: $letters", letters.last - letters.first + 1 >= 25)
        compose.runOnIdle { brand = false; home = true }
        compose.waitForIdle()
        val tagline = compose.onNodeWithTag("tagline", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("whole: $tagline", compose.onAllNodes(hasText("LIVE", substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertTrue("$tagline", tagline.right.value * dpi <= middle.left)
        // one letter more in the same size
        assertEquals(19f / 18, tagline.width / name.width, 0.01f)
        // the first letters of both, without the tails of the Cyrillic ones
        val first = picture().rows((25 * dpi).toInt()..(33 * dpi).toInt(), Sand, down = 28)
        assertTrue("$first, $letters", abs(first.first - letters.first) <= 1 && abs(first.last - letters.last) <= 1)
    }

    @Test @Config(qualifiers = "ru-w320dp-h640dp-450dpi")
    fun `on a narrow screen the signs stand closer before the percent goes`() {
        show(cut = IntRect(425, 0, 475, 76))
        assertTrue(shown(hasText("88%")).left.value > 0)
        val all = compose.onNodeWithTag("clock").getUnclippedBoundsInRoot()
        assertTrue("$all", all.left.value * dpi >= 475)
    }

    @Test @Config(qualifiers = "ru-w320dp-h640dp-450dpi")
    fun `on a narrow screen it is shorter, with big letters it goes`() {
        show(cut = IntRect(425, 0, 475, 76), fontScale = 1.3f)
        assertTrue(compose.onAllNodesWithTag("brand").fetchSemanticsNodes().isEmpty() || name().right.value * dpi <= 425)
    }

    @Test fun `it leads home and is not read aloud`() {
        show()
        compose.onNodeWithTag("brand-press").performClick()
        assertEquals(listOf("home"), said)
        compose.onNodeWithText("SANTA", substring = true).assertDoesNotExist()
    }

    @Test fun `the home screen has no second name`() {
        brand = false
        show()
        compose.onNodeWithTag("brand").assertDoesNotExist()
        compose.onNodeWithTag("brand-press").assertDoesNotExist()
    }

    // --- the unlit segments

    /** how far the lit segments shine by themselves, in pixels */
    private val REACH = 10

    /** Rows of the picture where [xs] has light at all, and where it has lit segments; the colour of the light under them. */
    private fun under(content: @androidx.compose.runtime.Composable () -> Unit): Triple<IntRange, IntRange, Int> {
        CrtFx.level = 1
        compose.setContent {
            CompositionLocalProvider(LocalSegments provides SegmentStyle.AMBER) { RetroTheme { Box(Modifier.fillMaxSize().background(Bg)) { content() } } }
        }
        val p = picture()
        val back = Color(ThemePalette.current.bg)
        val xs = 0 until p.width / 2
        val rows = 0 until (150 * dpi).toInt()
        val any = rows.filter { y -> xs.count { x -> !near(p.getPixel(x, y), back, 9) } > 6 }
        val lit = rows.filter { y -> xs.any { x -> p.getPixel(x, y).isNear(Color(SegmentStyle.AMBER.argb)) || p.getPixel(x, y).isNear(Sand) } }
        val glow = xs.map { p.getPixel(it, lit.last() + REACH) }.maxBy { it shr 8 and 255 }
        return Triple(any.first()..any.last(), lit.first()..lit.last(), glow)
    }

    /** Meant so, the look of the app: the unlit segments hang under the lit ones and shine green, as if lit from below. */
    private fun litFromBelow(content: @androidx.compose.runtime.Composable () -> Unit) {
        val (any, lit, glow) = under(content)
        assertTrue("the light $any under the digits $lit", any.last - lit.last > REACH + 3)
        assertTrue("green: ${Integer.toHexString(glow)}", (glow shr 8 and 255) > (glow shr 16 and 255) + 8)
    }

    @Test fun `a frequency is lit from below in green`() = litFromBelow { SegmentNumber("188.8", 16.sp) {} }
    @Test fun `the buffer and the timer too`() = litFromBelow { SegmentNumber("18:08", 11.sp) {} }
    @Test fun `the drums and the ring too`() = litFromBelow { Segments("18", 38.sp, Sand, SegmentStyle.Light(ghost = 0.12f, glow = 0.45f), under = SegmentStyle.UNDER_BIG) }

    @Test fun `the light under the clock is as low as it was at 12 sp, and is not cut off`() {
        val (any, lit, _) = under { WithClockAlone() }
        assertTrue("$any, the digits $lit", (any.last - lit.last) / (lit.last - lit.first + 1f) in 0.4f..0.75f)
    }

    @androidx.compose.runtime.Composable private fun WithClockAlone() =
        CompositionLocalProvider(LocalPhoneState provides PhoneState(null, net = Net.NONE), LocalCameraRects provides emptyList(), LocalNow provides { evening }) {
            // at the left half of the picture
            Box(Modifier.width(150.dp)) { WithClock(shown = true) {} }
        }

    private fun near(pixel: Int, c: Color, by: Int): Boolean = c.toArgb().let { a -> listOf(16, 8, 0).all { abs((pixel shr it and 255) - (a shr it and 255)) < by } }
}
