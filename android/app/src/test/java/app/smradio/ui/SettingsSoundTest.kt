package app.smradio.ui

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.CompositionLocalProvider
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
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h800dp")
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
            looks = { CompositionLocalProvider(LocalSegments provides look.segments) { LookSettings(look.copy(onSegments = { look = look.copy(segments = it) }, onPalette = { look = look.copy(palette = it) }, onDial = { look = look.copy(dial = it) }, onHearts = { look = look.copy(hearts = it) })) } },
            weather = { WeatherSettings(weather, {}, {}, {}, {}, onGlass = { weather = weather.copy(glassOn = it) }) },
        )
    }

    private var look by mutableStateOf(InterfaceLook())

    @Test fun `four parts, and everything has its place in them`() {
        settings()
        val order = listOf(
            "ВНЕШНИЙ ВИД", "ЦВЕТ ИНТЕРФЕЙСА", "ШКАЛА ЖАНРОВ", "СЕРДЕЧКИ", "СТИЛЬ ЦИФР", "СТИЛЬ ЭЛТ", "ШАПКА", "ПОГОДА", "ТЕКСТ ПЕСНИ ГОРИЗОНТАЛЬНО", "ИКОНКА", "КНОПКА НА ГЛАВНОМ ЭКРАНЕ",
            "РАДИО И ЗВУК", "КАЧЕСТВО ПОТОКА", "БУФЕР И СВЯЗЬ", "КОГДА ИГРАЕТ ДРУГОЕ ПРИЛОЖЕНИЕ", "ЗАПИСЬ (REC)", "ТАЙМЕР СНА, МИН", "БУДИЛЬНИК",
            "СТРАНЫ И СТАНЦИИ", "СТРАНЫ", "ПРОВЕРКА СТАНЦИЙ",
            "ОСТАЛЬНОЕ", "ИИ-СЕРВИСЫ", "РЕЖИМ ОТЛАДКИ",
        )
        for ((a, b) in order.zipWithNext()) assertTrue("$a, then $b", bounds(a).top < bounds(b).top)
    }

    @Test fun `the colour and the style of the digits are chosen here, with a sample`() {
        settings()
        compose.onNodeWithText("106.7").assertDoesNotExist()
        // the colour stands before the digits, both have an amber
        compose.onAllNodesWithText("ЯНТАРНЫЙ")[1].performScrollTo().performClick()
        assertEquals(SegmentStyle.AMBER, look.segments)
        compose.onNodeWithText("106.7").assertExists()
        compose.onAllNodesWithText("СИНИЙ")[0].performScrollTo().performClick()
        assertEquals(UiPalette.BLUE, look.palette)
        assertEquals(SegmentStyle.AMBER, look.segments)
    }

    @Test fun `the light of the dial is asked only in the green theme, the hearts in every one`() {
        settings()
        compose.onNodeWithText("ЗЕЛЁНАЯ").performScrollTo().performClick()
        assertEquals(DialLight.GREEN, look.dial)
        compose.onNodeWithText("ЯНТАРНАЯ").performScrollTo().performClick()
        assertEquals(DialLight.AMBER, look.dial)
        compose.onNodeWithTag("dial-sample").assertExists()
        for (t in listOf("ЯНТАРНАЯ", "ЗЕЛЁНАЯ")) assertTrue(t, bounds(t).let { it.left >= 0.dp && it.right <= 260.dp })
        compose.onAllNodesWithText("СИНИЙ")[0].performScrollTo().performClick()
        compose.onNodeWithText("ШКАЛА ЖАНРОВ").assertDoesNotExist()
        compose.onNodeWithText("В ЦВЕТ ИНТЕРФЕЙСА").performScrollTo().performClick()
        assertEquals(HeartLook.THEME, look.hearts)
        compose.onNodeWithText("КРАСНЫЕ").performScrollTo().performClick()
        assertEquals(HeartLook.RED, look.hearts)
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
        for (t in listOf("ТИШЕ", "ЧУЖОЙ ЗВУК", "ЦВЕТ ИНТЕРФЕЙСА", "ЯНТАРНЫЙ")) assertTrue(t, compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isEmpty())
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
        compose.onNodeWithText("Лёгкий иней или туман по краям экрана", substring = true).assertExists()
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
