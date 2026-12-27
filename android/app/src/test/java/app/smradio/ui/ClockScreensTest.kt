package app.smradio.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The time and the battery are in sight on every screen, upright and on its side. A new screen has to be added here:
 * its [Destination] is missed otherwise. Without them are only a photo over the whole screen and the ring of the alarm,
 * which has a big clock of its own.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w900dp-h900dp-mdpi")
class ClockScreensTest {
    @get:Rule val compose = createComposeRule()

    private val home = BackStack()
    private val car = home.openCar()

    /** what is open when the screen is shown */
    private val stacks = mapOf(
        "home" to home,
        "genre" to home.open(Destination.Genre("rock")),
        "guest" to home.open(Destination.Guest("fr")),
        "settings" to home.open(Destination.Settings),
        "alarm" to home.open(Destination.Alarm),
        "globe" to home.open(Destination.Globe),
        "car" to car,
        "car text" to car.showCarText(true),
        "car recordings" to car.open(Destination.CarRecordings),
        "car forecast" to car.open(Destination.Forecast),
        "equaliser" to home.open(Destination.Eq),
        "forecast" to home.open(Destination.Forecast),
        "recordings" to home.open(Destination.Recordings),
        "search of the recordings" to home.open(Destination.Recordings),
        "schedule" to home.open(Destination.Schedule),
        "start of a recording" to home.open(Destination.Schedule),
        "old countries" to home.open(Destination.Countries),
        "ai" to home.open(Destination.AiServices),
        "log" to home.open(Destination.Log),
        "weather test" to home.open(Destination.WeatherTest),
        "rules" to home.open(Destination.CountryRules),
        "network" to home.open(Destination.Proxy),
        "lyrics" to home.open(Destination.Lyrics),
        "reader" to home.open(Destination.LyricsReader),
        "saved lyrics" to home.open(Destination.SavedLyrics),
    )

    @Test fun `no screen is left out`() {
        val all = Destination::class.java.declaredClasses.filter { Destination::class.java.isAssignableFrom(it) }.map { it.simpleName }.toSet()
        assertEquals("a new screen: add it to AppScreens and here", all, stacks.values.flatMap { it.entries }.map { it.javaClass.simpleName }.toSet())
        assertEquals(AppScreens().screens.keys - "ringing", stacks.keys)
    }

    @Test fun `upright`() = all(DpSize(384.dp, 832.dp), lying = false)
    @Test fun `on its side`() = all(DpSize(832.dp, 384.dp), lying = true)
    @Test fun `on its side, a smaller phone, where the percent may give way`() = all(DpSize(732.dp, 360.dp), lying = true, percent = false)

    private fun all(size: DpSize, lying: Boolean, percent: Boolean = true) {
        val app = AppScreens().apply { landscape = lying; scale = 0.85f }
        var screen by mutableStateOf("home")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply { orientation = if (lying) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
            CompositionLocalProvider(LocalConfiguration provides config, LocalPhoneState provides PhoneState(87), LocalSegments provides SegmentStyle.AMBER) {
                Box(Modifier.requiredSize(size).testTag("phone")) {
                    val nav = stacks.getValue(screen)
                    key(screen) { WithClock(clockShown(lying), brand = brandShown(lying, nav), inHeader = headerClockShown(lying, nav)) { app.screens.getValue(screen)() } }
                }
            }
        }
        val wrong = ArrayList<String>()
        for (name in stacks.keys) {
            screen = name
            repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
            val phone = compose.onNodeWithTag("phone").fetchSemanticsNode().boundsInRoot
            val shown = if (lying) listOf(hasTestTag("landscape-clock"), said("Батарея"), said("87%")) else listOf(hasTestTag("clock-time"), said("Батарея"), said("87%"))
            // a look of the line that is measured and not used stays in the corner
            val boxes = shown.map { m -> boxes(m).singleOrNull { it.topLeft != Offset.Zero && it.width > 1 && it.height > 1 && phone.contains(it.topLeft) && it.right <= phone.right + 1 && it.bottom <= phone.bottom + 1 } }
            for ((i, what) in listOf("the time", "the battery", "the percent").withIndex()) if (boxes[i] == null && (percent || i < 2)) wrong += "$name: no $what"
            val time = boxes[0] ?: continue
            val battery = boxes[1] ?: continue
            val middle = (time.top + time.bottom) / 2
            if (time.right > battery.left && battery.top < time.bottom - 1) wrong += "$name: the battery $battery lies on the time $time"
            boxes[2]?.let { if (battery.right > it.left) wrong += "$name: the percent $it lies on the battery $battery" }
            if (time.right <= battery.left && kotlin.math.abs(middle - (battery.top + battery.bottom) / 2) > 1) wrong += "$name: the battery $battery is not level with the time $time"
            // nothing of the screen is under them
            val clock = boxes.filterNotNull().reduce { a, b -> Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }.deflate(1f)
            for (n in compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()) {
                val text = n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text }
                if (text == "87%" || text == "87" || text.matches(Regex("\\d\\d:\\d\\d")) || !n.boundsInRoot.overlaps(clock)) continue
                wrong += "$name: «$text» ${n.boundsInRoot} under the clock $clock"
            }
            // the side buttons are there only with the panel around the screen
            if (lying) assertEquals(name, frameOf(nav = stacks.getValue(name)) == Frame.PANEL, boxes(said("EQ")).isNotEmpty() && boxes(said("НАСТРОЙКИ")).isNotEmpty())
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private fun said(what: String) = SemanticsMatcher("says $what") { n ->
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == what } || n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith(what) }
    }

    private fun boxes(m: SemanticsMatcher) = compose.onAllNodes(m, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.distinct()
}
