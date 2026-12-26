package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.foundation.clickable
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmBook
import app.smradio.alarm.AlarmFlow
import app.smradio.alarm.AlarmRing
import app.smradio.alarm.AlarmTrouble
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.playback.LastStation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screen of the alarm, its line on the board, and the screen of the ring. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w384dp-h832dp-mdpi")
class AlarmScreenTest {
    @get:Rule val compose = createComposeRule()

    private class Book : AlarmBook {
        override val items = MutableStateFlow(emptyList<Alarm>())
        override fun save(alarm: Alarm) { items.value = items.value.filter { it.id != alarm.id } + listOf(alarm).filter { it.id != AlarmBook.AGAIN || it.enabled } }
    }

    private val book = Book()
    private val kcrw = Station("kcrw", "KCRW", streams = listOf(Stream("https://kcrw/hi", bitrate = 192), Stream("https://kcrw/lo", bitrate = 64)))
    private val power = Station("power", "Power 106", streams = listOf(Stream("https://power")))
    private var tests = 0

    @Before fun main() = Dispatchers.setMain(Dispatchers.Unconfined)
    @After fun noMain() = Dispatchers.resetMain()

    private fun vm() = AlarmViewModel(book, flowOf(LastStation("kcrw", listOf("kcrw"))), { listOf(kcrw, power) })

    private fun show(vm: AlarmViewModel = vm(), troubles: List<AlarmTrouble> = emptyList()): AlarmViewModel {
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                val alarm by vm.alarm.collectAsState()
                val again by vm.again.collectAsState()
                AlarmScreen(
                    alarm, again, AlarmActions(vm::change, vm::setStation, vm::setEnabled, { tests++ }, vm::cancelAgain, {}),
                    stations = { _, pick -> Text("choose power", Modifier.clickable { pick(power) }) }, troubles = { troubles },
                )
            }
        }
        return vm
    }

    private fun press(t: String) { compose.onNode(hasText(t, substring = true)).performScrollTo().performClick(); compose.waitForIdle() }
    private val kept get() = book.items.value.single { it.id != AlarmBook.AGAIN }

    @Test fun `the station that played last is there, on is set with its addresses`() {
        show()
        compose.onNodeWithText("KCRW ›").assertIsDisplayed()
        compose.onNodeWithText("если включить", substring = true).assertIsDisplayed()
        press("ВКЛЮЧИТЬ")
        assertTrue(kept.enabled)
        assertNotNull(kept.due)
        assertEquals("kcrw", kept.stationId)
        assertEquals(2, kept.streams.size)
        compose.onNodeWithText("если включить", substring = true).assertDoesNotExist()
        press("ВЫКЛЮЧИТЬ")
        assertFalse(kept.enabled)
        assertNull(kept.due)
    }

    @Test fun `the days, and what plays`() {
        val vm = show()
        press("Пн"); press("Вс"); press("Пн")
        assertEquals(setOf(7), kept.days)
        press("мелодия 15 с"); press("мои записи"); press("плавно за 30 с")
        assertEquals(Alarm.Tune.PHONE, kept.tune)
        assertEquals(Alarm.Instead.TUNE, kept.instead)
        assertFalse(kept.gently)
        press("Станция"); compose.onNodeWithText("choose power").performClick(); compose.waitForIdle()
        assertEquals("Power 106", vm.alarm.value.stationName)
        press("ПРОВЕРИТЬ")
        assertEquals(1, tests)
    }

    @Test fun `a turn of the drum of one that is on sets it anew`() {
        val vm = vm()
        vm.setEnabled(true)
        val before = kept.due
        show(vm)
        assertEquals("only looked at", before, kept.due)
        compose.onNodeWithTag("alarm-hours").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertNotEquals(7, kept.hour)
        assertNotEquals(before, kept.due)
        assertEquals(30, kept.minute)
    }

    @Test fun `ten minutes more can be taken back`() {
        val vm = vm()
        book.save(Alarm(id = AlarmBook.AGAIN, enabled = true, snoozed = true, due = System.currentTimeMillis() + 600_000))
        show(vm)
        press("Отложен до")
        assertNull(vm.again.value)
    }

    @Test fun `what the phone forbids is said once it is on`() {
        val vm = show(troubles = listOf(AlarmTrouble.FULL_SCREEN, AlarmTrouble.NOTIFICATIONS))
        compose.onAllNodesWithText("РАЗРЕШИТЬ").assertCountEquals(0)
        vm.setEnabled(true)
        compose.waitForIdle()
        compose.onAllNodesWithText("РАЗРЕШИТЬ").assertCountEquals(2)
        press("поверх экрана блокировки")
    }

    @Test @Config(qualifiers = "w832dp-h384dp-land-mdpi") fun `on its side the drums and the rest stand beside each other`() {
        show()
        compose.onNodeWithTag("alarm-minutes").assertIsDisplayed()
        press("ВКЛЮЧИТЬ")
        assertTrue(kept.enabled)
    }

    @Test fun `the board has the line of the alarm`() {
        var opened = 0
        var time by mutableStateOf<String?>(null)
        compose.setContent { Box(Modifier.fillMaxSize()) { WithClock(shown = true, alarm = BoardAlarm(time) { opened++ }) {} } }
        compose.onNodeWithTag("clock-press").performClick()
        compose.onNodeWithText("выкл").assertIsDisplayed()
        compose.runOnIdle { time = "07:30" }
        compose.onNodeWithText("07:30").assertIsDisplayed()
        compose.onNodeWithTag("board-alarm").performClick()
        compose.waitForIdle()
        assertEquals(1, opened)
        compose.onNodeWithTag("board-alarm").assertDoesNotExist()
    }

    @Test fun `the ring says what plays and has three buttons`() {
        var ring by mutableStateOf(AlarmRing(Alarm(stationName = "KCRW")))
        val said = mutableListOf<String>()
        compose.setContent { AlarmRingScreen(ring, { said += "more" }, { said += "listen" }, { said += "off" }) }
        compose.onNodeWithText("KCRW").assertIsDisplayed()
        compose.onNodeWithText("радио подключается…").assertIsDisplayed()
        ring = ring.copy(phase = AlarmFlow.Phase.RADIO, track = "Cher - Believe")
        compose.onNodeWithText("Cher - Believe").assertIsDisplayed()
        ring = ring.copy(phase = AlarmFlow.Phase.RECORDINGS, track = "ABBA - SOS")
        compose.onNodeWithText("Мои записи").assertIsDisplayed()
        compose.onNodeWithText("ЕЩЁ 10 МИНУТ").performClick()
        compose.onNodeWithText("СЛУШАТЬ ДАЛЬШЕ").performClick()
        compose.onNodeWithText("ВЫКЛЮЧИТЬ").performClick()
        assertEquals(listOf("more", "listen", "off"), said)
    }
}
