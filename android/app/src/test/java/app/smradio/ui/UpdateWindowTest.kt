package app.smradio.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.smradio.update.LookAnswer
import app.smradio.update.UpdateInfo
import app.smradio.update.UpdateProblem
import app.smradio.update.UpdateStage
import app.smradio.update.UpdateState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The window of an update and its part of the settings (D-231). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class UpdateWindowTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val file = """{"url":"https://github.com/DT5GEN/LARadio/releases/download/v0.8.0/a.apk","size":63964377,"sha256":"${"a".repeat(64)}"}"""
    private val info = UpdateInfo.parse("""{"version":"0.8.0","versionCode":900,"files":{"usual":$file,"oldPhones":$file},"news":{"en":["New"],"ru":["Новое радио"]}}""")
    private var ui by mutableStateOf(UpdateState(info, open = true))

    private fun show(metered: Boolean = false, plays: Boolean = false, notes: Boolean = true) = compose.setContent {
        UpdateWindow(ui, UpdateFacts("0.7.0", 63964377, "ru", metered, plays, notes), UpdateActions({ events += "go" }, { events += "later" }, { events += "cancel" }, { events += "allow" }, { events += "close" }, { events += "notes" }))
    }
    private fun seen(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun press(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test fun `what came out, how big it is and that nothing is lost`() {
        show()
        for (s in listOf("Вышла версия 0.8.0", "у вас 0.7.0 · 61 МБ", "Новое радио", "Избранное и записи останутся")) assertTrue(s, seen(s))
        assertFalse(seen("мобильная"))
        press("ОБНОВИТЬ"); press("ПОЗЖЕ")
        assertEquals(listOf("go", "later"), events)
    }

    @Test fun `paid megabytes and the music are named before the press`() {
        show(metered = true, plays = true)
        assertTrue(seen("скачается 61 МБ"))
        assertTrue(seen("музыка прервётся"))
    }

    @Test fun `before the press it is told that the app closes and comes back`() {
        show()
        for (stage in listOf(UpdateStage.OFFER, UpdateStage.READY)) {
            ui = ui.copy(stage = stage)
            assertTrue("$stage", seen("закроется и вернётся через несколько секунд"))
            assertFalse(seen("РАЗРЕШИТЬ УВЕДОМЛЕНИЯ"))
        }
    }

    @Test fun `forbidden notifications are named, and do not stand in the way`() {
        show(notes = false)
        assertTrue(seen("Уведомления запрещены"))
        press("РАЗРЕШИТЬ УВЕДОМЛЕНИЯ"); press("ОБНОВИТЬ")
        assertEquals(listOf("notes", "go"), events)
    }

    @Test fun `after it - what is new, once`() {
        compose.setContent { UpdatedWindow(info!!, "ru") { events += "read" } }
        assertTrue(seen("Обновлено до 0.8.0") && seen("Новое радио"))
        compose.onNodeWithText("ПОНЯТНО").performClick()
        assertEquals(listOf("read"), events)
    }

    @Test fun `every step`() {
        show(plays = true)
        ui = ui.copy(stage = UpdateStage.LOADING, percent = 43)
        assertTrue(seen("43"))
        press("ОТМЕНИТЬ")
        compose.onNodeWithText("ЗАКРЫТЬ").performClick()
        ui = ui.copy(stage = UpdateStage.CHECKING); assertTrue(seen("Проверяю"))
        ui = ui.copy(stage = UpdateStage.PERMISSION)
        press("ОТКРЫТЬ НАСТРОЙКИ")
        ui = ui.copy(stage = UpdateStage.READY)
        assertTrue(seen("музыка прервётся"))
        press("УСТАНОВИТЬ")
        ui = ui.copy(stage = UpdateStage.INSTALLING); assertTrue(seen("Устанавливаю"))
        assertEquals(listOf("cancel", "close", "allow", "go"), events)
    }

    @Test fun `every trouble has words of its own, none of them tells to remove the app`() {
        show()
        val said = UpdateProblem.entries.map { p ->
            ui = UpdateState(info, stage = if (p in listOf(UpdateProblem.RECORDING, UpdateProblem.ALARM_SOON)) UpdateStage.READY else UpdateStage.OFFER, percent = 40, problem = p)
            compose.waitForIdle()
            compose.onAllNodesWithText(".", substring = true).fetchSemanticsNodes().joinToString { it.config.toString() }
        }
        assertEquals(UpdateProblem.entries.size, said.toSet().size)
        ui = UpdateState(info, percent = 40, problem = UpdateProblem.NET)
        assertTrue(seen("скачано 40"))
        press("ПРОДОЛЖИТЬ")
        ui = UpdateState(info, problem = UpdateProblem.OTHER_KEY)
        assertTrue(seen("Не удаляйте приложение"))
    }

    @Test fun `the settings - the switch, the button and its answer`() {
        var answer by mutableStateOf<LookAnswer?>(null)
        compose.setContent { Column { UpdateSettings(true, answer, { events += "on $it" }, { events += "look" }) } }
        compose.onNodeWithText("ПРОВЕРИТЬ ОБНОВЛЕНИЕ").performClick()
        compose.onNodeWithText("Выкл").performClick()
        assertEquals(listOf("look", "on false"), events)
        for ((a, words) in listOf(LookAnswer.NEWEST to "самая новая", LookAnswer.NO_NET to "Нет сети", LookAnswer.NO_ANSWER to "не отвечает", LookAnswer.OFF to "выключено", LookAnswer.LOOKING to "Смотрю")) {
            answer = a
            assertTrue(words, seen(words))
        }
    }
}
