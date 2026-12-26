package app.smradio.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.schedule.RecPlan
import app.smradio.schedule.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Расписание": a new recording from station to save, a plan switched off, deleted, edited. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class ScheduleScreenTest {
    @get:Rule val compose = createComposeRule()

    private val catalog = Catalog(
        genres = listOf(Genre("hiphop", "Hip-hop", "Хип-хоп", 1)),
        stations = listOf(Station(id = "power", name = "POWER 106", region = "la", frequency = "105.9 FM", genres = listOf("hiphop"), streams = listOf(Stream("http://power")))),
    )
    private val hour = 3_600_000L
    private val later = System.currentTimeMillis() + 3 * hour

    private val added = mutableListOf<RecPlan>()
    private val updated = mutableListOf<RecPlan>()
    private val events = mutableListOf<String>()

    private fun show(plans: List<RecPlan> = emptyList()) = compose.setContent {
        ScheduleScreen(
            plans = plans, catalog = catalog, tabs = listOf(Region("la", nameRu = "Лос-Анджелес")), playingRegion = "la", favorites = emptySet(),
            landscape = false, onBack = {}, onAdd = { added += it }, onDelete = { events += "delete ${it.id}" }, onToggle = { events += "toggle ${it.id}" },
            onUpdate = { updated += it },
        )
    }

    private fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `with no plans it explains what the screen is for`() {
        show()
        assertTrue(has("Здесь будут записи эфиров"))
    }

    @Test fun `a new recording goes from the station to the saved plan`() {
        show()
        compose.onNodeWithText("＋ НОВАЯ ЗАПИСЬ").performClick()
        compose.onNodeWithText("POWER 106").performClick()
        assertTrue(has("Новая запись"))
        compose.onNodeWithText("90").performClick()
        compose.onNodeWithText("Каждый день").performClick()
        compose.onNodeWithText("СОХРАНИТЬ").performClick()
        val plan = added.single()
        assertEquals("power", plan.stationId)
        assertEquals(listOf("hiphop"), plan.genres)
        assertEquals(90, plan.durationMin)
        assertEquals(Repeat.DAILY, plan.repeat)
        assertTrue("an hour ahead, on the hour", plan.startMs > System.currentTimeMillis() && plan.startMs % 60_000 == 0L)
        assertTrue("back to the list", has("Расписание"))
    }

    @Test fun `a plan is switched off and deleted from its row`() {
        show(listOf(RecPlan("p", "power", "POWER 106", startMs = later, durationMin = 60)))
        compose.onNodeWithText("ВКЛ").performClick()
        compose.onNodeWithText("✕").performClick()
        assertEquals(listOf("toggle p", "delete p"), events)
    }

    @Test fun `a tap on a plan edits it and keeps its id`() {
        show(listOf(RecPlan("p", "power", "POWER 106", startMs = later, durationMin = 60)))
        compose.onNodeWithText("POWER 106").performClick()
        assertTrue(has("Изменить запись"))
        compose.onNodeWithText("120").performClick()
        compose.onNodeWithText("СОХРАНИТЬ").performClick()
        assertEquals("p", updated.single().id)
        assertEquals(120, updated.single().durationMin)
        assertTrue(added.isEmpty())
    }
}
