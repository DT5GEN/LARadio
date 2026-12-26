package app.smradio.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import app.smradio.data.Region
import app.smradio.data.regionOf
import app.smradio.text.UiText
import androidx.compose.ui.unit.dp
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The country chosen by the globe and the drum. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class GlobeScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val picked = mutableListOf<String>()
    private var backs = 0
    private var mine by mutableStateOf(listOf("ru", "ua"))
    private var msg by mutableStateOf<Pair<UiText, Boolean>?>(null)
    private var state by mutableStateOf<Map<String, CountrySyncState>>(emptyMap())
    private val events = mutableListOf<String>()
    private fun star(add: Boolean) = compose.onNodeWithContentDescription(if (add) "Добавить в избранные страны" else "Убрать из избранных стран")
    private fun tools() = compose.onNodeWithContentDescription("Станции: обновить, добавить свою, импорт")

    private fun show(current: String = "it", landscape: Boolean = false) {
        compose.setContent {
            RetroTheme {
                GlobeScreen(
                    current, landscape, mine = mine.map { regionOf(it) ?: Region("la", nameRu = "Лос-Анджелес") },
                    work = CountryWork(
                        info = mapOf("ua" to (System.currentTimeMillis() to 210)), state = state, msg = msg, busy = false,
                        onUpdate = { events += "update ${it.joinToString()}" }, onAdd = { code, name, _, _, _ -> events += "add $code $name" }, onImport = { _, _ -> }, onClear = { msg = null },
                    ),
                    onStar = { id, instead -> events += "star $id $instead" }, onBack = { backs++ }, onPick = { picked += it },
                )
            }
        }
        compose.waitForIdle()
    }
    private fun row(name: String) = compose.onNodeWithText(name)
    private fun choose() = compose.onNodeWithText("ВЫБРАТЬ СТРАНУ")
    private fun search() = compose.onNode(hasSetTextAction())

    @Test fun `it opens at the open country, in the order of the alphabet`() {
        show()
        row("Италия").assertIsDisplayed().assertIsSelected()
        assertTrue(row("Испания").getUnclippedBoundsInRoot().top < row("Италия").getUnclippedBoundsInRoot().top)
        assertTrue(row("Казахстан").getUnclippedBoundsInRoot().top > row("Италия").getUnclippedBoundsInRoot().top)
        choose().performClick()
        assertEquals(listOf("it"), picked)
    }

    @Test fun `a row beside comes to the arrow, the one at the arrow opens`() {
        show()
        row("Казахстан").performClick()
        compose.waitForIdle()
        assertEquals("not opened yet", emptyList<String>(), picked)
        row("Казахстан").assertIsSelected().performClick()
        assertEquals(listOf("kz"), picked)
    }

    @Test fun `the globe turned by a finger leads the drum`() {
        show()
        compose.onNodeWithTag("globe").performTouchInput { swipe(center, center + Offset(0f, -width * 0.42f), 400) }
        compose.waitForIdle()
        choose().performClick()
        assertTrue("south of Italy: $picked", picked.single() in listOf("ng", "za", "ke", "eg", "ma"))
    }

    @Test fun `the search narrows the drum`() {
        show()
        search().performTextInput("казах")
        compose.waitForIdle()
        row("Казахстан").assertIsSelected()
        row("Италия").assertDoesNotExist()
        choose().assertIsEnabled().performClick()
        assertEquals(listOf("kz"), picked)
    }

    @Test fun `nothing found is said in the drum and nothing can be chosen`() {
        show()
        search().performTextInput("ъъъ")
        compose.waitForIdle()
        row("Такой страны нет в списке.").assertIsDisplayed()
        choose().assertIsNotEnabled()
        compose.onNodeWithText("‹ НАЗАД").performClick()
        assertEquals(1, backs)
    }

    @Test fun `the globe takes the room over the search`() {
        show()
        val globe = compose.onNodeWithTag("globe").getUnclippedBoundsInRoot()
        val find = search().getUnclippedBoundsInRoot()
        val ok = choose().getUnclippedBoundsInRoot()
        assertTrue(globe.bottom <= find.top && globe.bottom - globe.top > 350.dp)
        assertTrue(ok.top > row("Казахстан").getUnclippedBoundsInRoot().bottom && ok.bottom <= 832.dp)
    }

    @Test @Config(qualifiers = "ru-w832dp-h384dp-mdpi")
    fun `on its side the globe is at the left`() {
        show(landscape = true)
        val globe = compose.onNodeWithTag("globe").getUnclippedBoundsInRoot()
        assertTrue(globe.right <= search().getUnclippedBoundsInRoot().left && globe.bottom - globe.top > 300.dp)
        choose().assertIsDisplayed()
        row("Италия").assertIsSelected()
    }

    @Test @Config(qualifiers = "ru-w320dp-h480dp-mdpi")
    fun `a small screen has all of it`() {
        show()
        compose.onNodeWithTag("globe").assertIsDisplayed()
        row("Италия").assertIsDisplayed()
        choose().assertIsDisplayed()
    }

    @Test fun `a favourite above leads the globe and the drum to its country and opens nothing`() {
        show()
        val fav = compose.onNodeWithText("Украина", substring = true)
        assertTrue(fav.getUnclippedBoundsInRoot().bottom <= compose.onNodeWithTag("globe").getUnclippedBoundsInRoot().top)
        fav.performClick()
        compose.waitForIdle()
        assertEquals(emptyList<String>(), picked)
        row("Украина").assertIsSelected()
        choose().performClick()
        assertEquals(listOf("ua"), picked)
    }

    @Test fun `a favourite is found again after a search for another`() {
        show()
        search().performTextInput("казах")
        compose.waitForIdle()
        compose.onNodeWithText("Украина", substring = true).performClick()
        compose.waitForIdle()
        row("Украина").assertIsSelected()
    }

    @Test fun `the star adds the country at the arrow, on a favourite it takes it away`() {
        show()
        star(add = true).performClick()
        assertEquals(listOf("star it null"), events)
        mine = listOf("ru", "it")
        compose.waitForIdle()
        star(add = false).performClick()
        assertEquals("star it null", events.last())
        assertEquals("the country is not opened", emptyList<String>(), picked)
    }

    @Test fun `with three the listener says which one goes`() {
        mine = listOf("ru", "ua", "la")
        show()
        star(add = true).performClick()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithText("Какую страну заменить?").assertIsDisplayed()
        compose.onNode(hasText("Россия") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("star it ru"), events)
        compose.onNodeWithText("Какую страну заменить?").assertDoesNotExist()
    }

    @Test fun `the last favourite stays, and why is said`() {
        mine = listOf("it")
        show()
        star(add = false).performClick()
        assertEquals(emptyList<String>(), events)
        compose.onNodeWithText("Должна остаться хотя бы одна страна.").assertIsDisplayed()
    }

    @Test fun `all that the old screen could is behind one button`() {
        show()
        tools().performClick()
        compose.onNodeWithText("Украина: 210 ст.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("ИМПОРТ ФАЙЛА").assertIsDisplayed()
        compose.onNodeWithText("ОБНОВИТЬ СТАНЦИИ").performClick()
        assertEquals(listOf("update ru, ua, it"), events)
        tools().performClick()
        compose.onNodeWithText("СВОЯ СТАНЦИЯ").performClick()
        compose.onNode(hasText("Италия", substring = true) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        compose.onNodeWithText("Новая станция").assertIsDisplayed()
    }

    @Test fun `what goes on and what went wrong is said on the screen`() {
        show()
        msg = UiText.Raw("Обновляю") to false
        compose.waitForIdle()
        compose.onNodeWithText("Обновляю").assertIsDisplayed()
        msg = null
        state = mapOf("it" to CountrySyncState(error = UiText.Raw("нет сети")))
        compose.waitForIdle()
        compose.onNodeWithText("нет сети", substring = true).assertIsDisplayed()
        choose().assertIsDisplayed()
    }

    @Test fun `it has its own place in the stack`() {
        val s = BackStack().open(Destination.Genre("rock")).open(Destination.Globe)
        assertEquals(s, BackStack.decode(s.encode()))
        assertEquals(Destination.Genre("rock"), s.back().top)
    }
}
