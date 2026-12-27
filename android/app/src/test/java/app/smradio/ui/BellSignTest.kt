package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bell at the clock while an alarm is set (D-235). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-xhdpi")
class BellSignTest {
    @get:Rule val compose = createComposeRule()
    private val events = ArrayList<String>()

    private fun show(bell: Boolean = true, disk: Boolean = false, cut: IntRect? = null, wide: Int = 384, fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalCameraRects provides listOfNotNull(cut), LocalPhoneState provides PhoneState(87, net = Net.WIFI),
            LocalUpdateSign provides if (disk) UpdateSign(false) { events += "update" } else null,
            LocalBellSign provides if (bell) BellSign("07:30") { events += "alarm" } else null,
        ) { Box(Modifier.requiredWidth(wide.dp).fillMaxSize().background(Bg)) { WithClock(shown = true, brand = true, alarm = BoardAlarm("07:30") { events += "clock" }) {} } }
    }
    private fun at(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private fun none(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(0)

    @Test fun `no alarm, no bell`() { show(bell = false); none("bell-sign") }

    @Test fun `it stands left of the clock and leads to the alarm`() {
        show()
        val bell = at("bell-sign"); val clock = at("clock"); val brand = at("brand")
        assertTrue("$brand $bell $clock", brand.right < bell.left && bell.right < clock.left && clock.left - bell.right < 10.dp)
        compose.onNodeWithContentDescription("07:30", substring = true).performClick()
        assertEquals(listOf("alarm"), events)
    }

    @Test fun `with the disk each has its own press`() {
        show(disk = true)
        val bell = at("bell-sign"); val disk = at("update-sign")
        assertTrue("$disk $bell", disk.right < bell.left)
        assertTrue("${at("update-press")} $bell", at("update-press").right <= bell.left && at("bell-press").left >= at("update-press").right)
        compose.onNodeWithTag("bell-press").performClick(); compose.onNodeWithTag("update-press").performClick()
        assertEquals(listOf("alarm", "update"), events)
    }

    @Test fun `the clock stands where it is without it`() {
        show()
        assertEquals(384f - 16f, at("clock").right.value, 0.6f)
    }

    @Test fun `without room for both the disk stays`() {
        show(disk = true, wide = 176)
        compose.onNodeWithTag("bell-sign", useUnmergedTree = true).assertIsNotDisplayed()
        val disk = at("update-sign"); val clock = at("clock")
        assertTrue("$disk $clock", disk.right < clock.left && clock.left - disk.right < 12.dp)
    }

    @Test fun `not under the camera`() {
        show(cut = IntRect(400, 0, 470, 54))
        val bell = at("bell-sign")
        assertTrue("$bell", bell.right <= 200.dp || bell.left >= 235.dp)
    }

    @Test fun `on its side it stands beside the battery and has its press`() {
        compose.setContent {
            CompositionLocalProvider(LocalPhoneState provides PhoneState(87), LocalBellSign provides BellSign("07:30") { events += "alarm" }) {
                Box(Modifier.requiredWidth(260.dp)) { BigClock(onPress = { events += "clock" }) }
            }
        }
        assertTrue(at("bell-sign").right < at("battery").left)
        compose.onNodeWithTag("bell-press").performClick()
        assertEquals(listOf("alarm"), events)
    }
}
