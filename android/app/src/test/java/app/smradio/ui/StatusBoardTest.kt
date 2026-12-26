package app.smradio.ui

import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The signs beside the clock and the board that the press on them opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class StatusBoardTest {
    @get:Rule val compose = createComposeRule()

    private var phone by mutableStateOf(PhoneState(battery = 87, charging = false, net = Net.WIFI, wifiOn = true, gps = true))

    private fun show(fontScale: Float = 1f, cut: IntRect = IntRect(183, 0, 201, 27)) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalCameraRects provides listOf(cut), LocalPhoneState provides phone) {
            Box(Modifier.fillMaxSize()) { WithClock(shown = true, board = true) {} }
        }
    }

    // the clock is made in several looks, the one on the screen has the tag
    private fun shown(what: SemanticsMatcher) = compose.onAllNodes(what and hasAnyAncestor(hasTestTag("clock")), useUnmergedTree = true)
    private fun signs(say: String) = shown(hasContentDescription(say)).fetchSemanticsNodes().size
    private fun sign(say: String): DpRect = shown(hasContentDescription(say)).onFirst().getUnclippedBoundsInRoot()
    private fun text(t: String): DpRect = shown(hasText(t)).onFirst().getUnclippedBoundsInRoot()
    private fun time(): DpRect = shown(hasTestTag("clock-time")).onFirst().getUnclippedBoundsInRoot()
    private fun change(to: PhoneState) { compose.runOnIdle { phone = to }; compose.waitForIdle() }
    private fun openBoard() { compose.onNodeWithTag("clock-press").performClick(); compose.waitForIdle() }
    private fun started() = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.action

    @Test fun `the navigation, the network, the time, the battery and the percent stand in this order`() {
        show()
        val row = listOf(sign("Навигация включена"), sign("Wi-Fi"), time(), sign("Батарея"), text("87%"))
        for ((a, b) in row.zipWithNext()) assertTrue("$a then $b", a.right <= b.left)
        assertEquals(368f, row.last().right.value, 0.5f)
        assertTrue("right of the camera", row.first().left >= 201.dp)
    }

    @Test fun `the time does not move when the signs left of it change`() {
        show()
        val at = time()
        for (p in listOf(phone.copy(gps = false), phone.copy(net = Net.MOBILE), phone.copy(net = Net.NONE), phone.copy(charging = true))) {
            change(p)
            assertEquals("$p", at, time())
        }
        change(phone.copy(net = Net.MOBILE, gps = false, charging = false))
        assertEquals(listOf(0, 0, 1), listOf(signs("Навигация включена"), signs("Wi-Fi"), signs("Мобильная сеть")))
        change(phone.copy(net = Net.NONE))
        assertEquals(1, signs("Нет сети"))
    }

    @Test @Config(qualifiers = "ru-w320dp-h640dp-mdpi")
    fun `on a narrow screen with big letters the time and the battery stay`() {
        show(fontScale = 1.3f, cut = IntRect(151, 0, 169, 27))
        assertTrue(time().left >= 169.dp)
        assertTrue(sign("Батарея").right <= 304.5.dp)
        assertEquals("the percent went", 0, shown(hasText("87%")).fetchSemanticsNodes().size)
        assertTrue("nothing under the camera", compose.onNodeWithTag("clock").getUnclippedBoundsInRoot().left >= 169.dp)
    }

    @Test fun `the press opens the board, the hold does nothing`() {
        show()
        compose.onNodeWithTag("clock-press").performTouchInput { longClick(durationMillis = 1_500) }
        compose.waitForIdle()
        compose.onNodeWithText("Навигация включена").assertDoesNotExist()
        openBoard()
        for (t in listOf("Wi-Fi включён", "ОКНО Wi-Fi ›", "Навигация включена", "НАСТРОЙКИ ›", "87 %")) compose.onNodeWithText(t).assertIsDisplayed()
        compose.onNodeWithText("Переключает сам телефон", substring = true).assertIsDisplayed()
    }

    @Test fun `the buttons lead to the pages of the phone and the board changes at once`() {
        show()
        openBoard()
        compose.onNodeWithText("ОКНО Wi-Fi ›").performClick()
        assertEquals(Settings.Panel.ACTION_WIFI, started())
        change(phone.copy(net = Net.MOBILE, wifiOn = false, charging = true))
        compose.onNodeWithText("Wi-Fi выключен, мобильная сеть").assertIsDisplayed()
        compose.onNodeWithText("87 %, заряжается").assertIsDisplayed()
        compose.onNodeWithText("НАСТРОЙКИ ›").performClick()
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, started())
        change(phone.copy(gps = false, net = Net.NONE))
        compose.onNodeWithText("Навигация выключена").assertIsDisplayed()
        compose.onNodeWithText("Нет сети").assertIsDisplayed()
    }

    @Test fun `a phone without such a page does not close the app`() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        show()
        openBoard()
        compose.onNodeWithText("ОКНО Wi-Fi ›").performClick()
        compose.onNodeWithText("НАСТРОЙКИ ›").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Навигация включена").assertIsDisplayed()
    }
}
