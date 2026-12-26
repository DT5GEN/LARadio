package app.smradio.ui

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.smradio.data.ProxyConfig
import app.smradio.data.ScanState
import app.smradio.data.Settings
import app.smradio.playback.OtherAudio
import app.smradio.skins.AppIcon
import app.smradio.text.UiText
import app.smradio.weather.City
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the listener finds in the usual settings: another app's sound and the glass effects of the weather. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h800dp")
class SettingsSoundTest {
    @get:Rule val compose = createComposeRule()
    private var mode by mutableStateOf(OtherAudio.Mode.of(null))
    private var afterMusic by mutableStateOf(true)
    private var icon by mutableStateOf(AppIcon.SUNSET)
    private var weather by mutableStateOf(WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, glassOn = false))

    private fun settings() = compose.setContent {
        SettingsScreen(
            settings = Settings(), sleepEnd = null, onQuality = {}, onBuffer = {}, onSleep = {}, onCrt = {}, onRecMode = {}, scan = ScanState(),
            onHealthScan = {}, onHideDead = {}, onScanNow = {}, onStopScan = {}, onDebug = {}, onOpenLog = {}, onShareLog = {}, onCountries = {},
            onAdmin = {}, onBack = {}, otherAudio = mode, onOtherAudio = { mode = it }, afterMusic = afterMusic, onAfterMusic = { afterMusic = it }, icon = icon, onIcon = { icon = it },
            weather = { WeatherSettings(weather, {}, {}, {}, {}, onGlass = { weather = weather.copy(glassOn = it) }) },
        )
    }

    private fun bounds(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot()

    @Test fun `another app's sound is a usual setting, the pause stands first`() {
        settings()
        compose.onNodeWithText("КОГДА ИГРАЕТ ДРУГОЕ ПРИЛОЖЕНИЕ").performScrollTo()
        val pause = bounds("ПАУЗА")
        for (other in listOf("ТИШЕ 20 %", "ТИШЕ 10 %", "НЕ ТРОГАТЬ")) {
            val b = bounds(other)
            assertTrue(other, b.top > pause.top || b.left > pause.left)
            assertTrue("$other fits on a narrow phone", b.right <= 360.dp && b.left >= 0.dp)
        }
        compose.onNodeWithText("ТИШЕ 10 %").performScrollTo().performClick()
        assertEquals(OtherAudio.Mode.DUCK_QUIET, mode)
        compose.onNodeWithText("ПАУЗА").performScrollTo().performClick()
        assertEquals(OtherAudio.Mode.PAUSE, mode)
    }

    @Test fun `after music and YouTube - go on or wait, only where the radio steps back at all`() {
        settings()
        compose.onNodeWithText("ПОСЛЕ МУЗЫКИ И YOUTUBE").performScrollTo()
        compose.onNodeWithText("ЖДАТЬ НАЖАТИЯ").performScrollTo().performClick()
        assertEquals(false, afterMusic)
        compose.onNodeWithText("ПРОДОЛЖАТЬ").performScrollTo().performClick()
        assertEquals(true, afterMusic)
        for (t in listOf("ПРОДОЛЖАТЬ", "ЖДАТЬ НАЖАТИЯ")) assertTrue(t, bounds(t).let { it.left >= 0.dp && it.right <= 360.dp })
        compose.onNodeWithText("НЕ ТРОГАТЬ").performScrollTo().performClick()
        compose.onNodeWithText("ПОСЛЕ МУЗЫКИ И YOUTUBE").assertDoesNotExist()
    }

    @Test fun `the hidden menu has it no more`() {
        compose.setContent {
            ProxyScreen(
                config = ProxyConfig(), tests = emptyMap(), onMode = {}, onImport = { _, _ -> UiText.Raw("") }, onRemove = {}, onTest = {},
                onTestAll = {}, lockedCount = 0, onRules = {}, aiCount = 0, onAi = {}, onBack = {},
            )
        }
        for (t in listOf("ТИШЕ", "ЧУЖОЙ ЗВУК")) assertTrue(t, compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test fun `the board of the phone by the press on the clock is switched on there`() {
        var board by mutableStateOf(false)
        compose.setContent {
            ProxyScreen(
                config = ProxyConfig(), tests = emptyMap(), onMode = {}, onImport = { _, _ -> UiText.Raw("") }, onRemove = {}, onTest = {},
                onTestAll = {}, lockedCount = 0, onRules = {}, aiCount = 0, onAi = {}, onBack = {}, board = HiddenSwitch(board) { board = it },
            )
        }
        compose.onNodeWithTag("board-on").performScrollTo().performClick()
        assertTrue(board)
        compose.onNodeWithTag("board-off").performScrollTo().performClick()
        assertTrue(!board)
    }

    @Test fun `the glass switch comes before the city and says in a line what it is`() {
        settings()
        compose.onNodeWithText("СТЕКЛО ПО ПОГОДЕ").performScrollTo()
        assertTrue(bounds("СТЕКЛО ПО ПОГОДЕ").top < bounds("Город: Kyiv, UA").top)
        compose.onNodeWithText("Иней, туман, капли дождя и снежинки", substring = true).assertExists()
        // the first "ВКЛ" switches the weather itself
        compose.onNodeWithText("ВКЛ").performScrollTo().performClick()
        assertTrue(weather.glassOn)
    }

    @Test fun `the icon is chosen by hand, the time of day is not offered`() {
        settings()
        compose.onNodeWithText("ИКОНКА").performScrollTo()
        compose.onNodeWithText("НОЧЬ").performScrollTo().performClick()
        assertEquals(AppIcon.NIGHT, icon)
        compose.onNodeWithText("ЗАКАТ").performScrollTo().performClick()
        assertEquals(AppIcon.SUNSET, icon)
        assertTrue(compose.onAllNodesWithText("СУТОК", substring = true).fetchSemanticsNodes().isEmpty())
    }
}
