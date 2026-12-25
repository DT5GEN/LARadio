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
import androidx.compose.ui.geometry.Offset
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
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w384dp-h832dp-mdpi")
class GlobeScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val picked = mutableListOf<String>()
    private var backs = 0

    private fun show(current: String = "it", landscape: Boolean = false) {
        compose.setContent { RetroTheme { GlobeScreen(current, landscape, onBack = { backs++ }, onPick = { picked += it }) } }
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

    @Test @Config(qualifiers = "w832dp-h384dp-mdpi")
    fun `on its side the globe is at the left`() {
        show(landscape = true)
        val globe = compose.onNodeWithTag("globe").getUnclippedBoundsInRoot()
        assertTrue(globe.right <= search().getUnclippedBoundsInRoot().left && globe.bottom - globe.top > 300.dp)
        choose().assertIsDisplayed()
        row("Италия").assertIsSelected()
    }

    @Test @Config(qualifiers = "w320dp-h480dp-mdpi")
    fun `a small screen has all of it`() {
        show()
        compose.onNodeWithTag("globe").assertIsDisplayed()
        row("Италия").assertIsDisplayed()
        choose().assertIsDisplayed()
    }

    @Test fun `it has its own place in the stack`() {
        val s = BackStack().open(Destination.Genre("rock")).open(Destination.Globe)
        assertEquals(s, BackStack.decode(s.encode()))
        assertEquals(Destination.Genre("rock"), s.back().top)
    }
}
