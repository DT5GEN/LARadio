package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The genre is changed right in the address line. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w384dp-h832dp-mdpi")
class GenreChoiceTest {
    @get:Rule val compose = createComposeRule()

    // more than fit on the side, given not in their order
    private val genres = (12 downTo 1).map { Genre("g$it", "G$it", "Жанр $it", it) } + Genre("none", "None", "Пустой", 0)
    private val catalog = Catalog(
        regions = listOf(Region("la", "Los Angeles", "Лос-Анджелес")), genres = genres,
        stations = (1..12).flatMap { g -> (1..if (g == 2) 30 else g).map { Station("ru-$g-$it", "Станция $g-$it", region = "ru", genres = listOf("g$g")) } } +
            Station("fip", "FIP", region = "fr", genres = listOf("g3")),
    )
    private var genre by mutableStateOf("g2")
    private var guest by mutableStateOf<String?>(null)

    @Composable private fun Screen(landscape: Boolean = false) {
        val region = RegionView.of(catalog, listOf("ru", "la"), "ru", guest)
        val path = rememberCountryPath(catalog, region, genre, onHome = {}, onCountry = {}, onAdd = { _, _ -> }, onGenre = { genre = it })
        CompositionLocalProvider(LocalScreenPath provides path) {
            GenreScreen(genres.first { it.id == genre }, landscape, region.stations.filter { genre in it.genres }, emptySet(), null, {}, { _, _ -> }, {}, {})
        }
    }

    private fun show(fontScale: Float = 1f, landscape: Boolean = false) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalCameraRects provides listOf(IntRect(183, 0, 201, 27)), LocalPhoneState provides PhoneState(87)) {
            Box(Modifier.fillMaxSize()) { if (landscape) Screen(true) else WithClock(shown = true) { Screen() } }
        }
    }

    private fun title(name: String = "Жанр 2") = compose.onNodeWithContentDescription("Жанр: $name, сменить")
    private fun open() { title().performClick(); compose.waitForIdle() }

    @Test fun `the list has the genres with stations in the order of the home screen, and how many there are`() {
        show()
        assertTrue(title().getUnclippedBoundsInRoot().height >= 48.dp)
        open()
        // the title in the line has the same name: the one in the list is the last
        val rows = (1..12).map { compose.onAllNodesWithText("Жанр $it").onLast().getUnclippedBoundsInRoot() }
        for ((a, b) in rows.zipWithNext()) assertTrue("$a over $b", a.bottom <= b.top)
        compose.onNodeWithText("Пустой").assertDoesNotExist()
        compose.onNodeWithText("30").assertIsDisplayed()
        compose.onNodeWithText("12").assertIsDisplayed()
    }

    @Test fun `the chosen one takes the place, its stations are shown from the first`() {
        show()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(25)
        open()
        compose.onNodeWithText("Жанр 12").performClick()
        compose.waitForIdle()
        assertEquals("g12", genre)
        title("Жанр 12").assertIsDisplayed()
        compose.onNodeWithText("Станция 12-1").assertIsDisplayed()
        compose.onNodeWithText("Жанр 5").assertDoesNotExist()
    }

    @Test fun `holding does the same`() {
        show()
        title().performTouchInput { longClick(durationMillis = 1_300) }
        compose.waitForIdle()
        compose.onNodeWithText("Жанр 5").assertIsDisplayed()
    }

    @Test fun `a guest has the genres of its own`() {
        guest = "fr"
        genre = "g3"
        show()
        title("Жанр 3").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Жанр 3").onLast().assertIsDisplayed()
        compose.onNodeWithText("Жанр 2").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w832dp-h384dp-land-mdpi")
    fun `on the side a long list scrolls inside the screen`() {
        show(landscape = true)
        open()
        compose.onNodeWithText("Жанр 12").performScrollTo().assertIsDisplayed()
        assertTrue(compose.onNodeWithText("Жанр 12").getUnclippedBoundsInRoot().bottom <= 384.dp)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `on a narrow screen with big letters the mark of the list stays`() {
        show(fontScale = 1.3f)
        val mark = compose.onAllNodesWithText("▾", useUnmergedTree = true).onLast().getUnclippedBoundsInRoot()
        assertTrue("$mark", mark.left > 100.dp && mark.right <= 320.dp)
    }

    @Test fun `the open list is still open after the phone is turned`() {
        val turn = StateRestorationTester(compose)
        turn.setContent { Screen() }
        open()
        turn.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Жанр 5").assertIsDisplayed()
    }

    @Test fun `back leads where it led from the genre before`() {
        val s = BackStack().open(Destination.Genre("rock"))
        assertEquals(listOf<Destination>(Destination.Genre("jazz")), s.changeGenre("jazz").entries)
        val guest = s.openGuest("fr")
        assertEquals(listOf(Destination.Guest("fr"), Destination.Genre("jazz")), guest.changeGenre("jazz").entries)
        assertEquals(guest.back(), guest.changeGenre("jazz").back())
        assertEquals("nothing to change", BackStack(), BackStack().changeGenre("jazz"))
    }
}
