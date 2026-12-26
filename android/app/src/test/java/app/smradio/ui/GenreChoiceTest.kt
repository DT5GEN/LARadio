package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The genre is changed on the dial over its stations. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class GenreChoiceTest {
    @get:Rule val compose = createComposeRule()

    // given not in their order
    private val genres = (11 downTo 1).map { Genre("g$it", "G$it", "Жанр $it", it) } + Genre("none", "None", "Пустой", 0)
    private val catalog = Catalog(
        regions = listOf(Region("la", "Los Angeles", "Лос-Анджелес")), genres = genres,
        stations = (1..11).flatMap { g -> (1..30).map { Station("ru-$g-$it", "Станция $g-$it", region = "ru", genres = listOf("g$g")) } } +
            listOf("g2", "g3", "g7").map { Station("fr-$it", "FIP $it", region = "fr", genres = listOf(it)) } + Station("ge", "Fortuna", region = "ge", genres = listOf("g3")),
    )
    private var genre by mutableStateOf("g2")
    private var guest by mutableStateOf<String?>(null)
    private val changes = mutableListOf<String>()
    private val clicks = mutableListOf<HapticFeedbackType>()
    private val haptic = object : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { clicks += hapticFeedbackType } }

    @After fun green() { ThemePalette.current = UiPalette.GREEN }

    @Composable private fun Screen(landscape: Boolean = false) {
        val region = RegionView.of(catalog, listOf("ru", "la"), "ru", guest)
        val path = rememberCountryPath(catalog, region, genre, onHome = {}, onCountry = {}, onAdd = { _, _ -> })
        CompositionLocalProvider(LocalScreenPath provides path, LocalHapticFeedback provides haptic) {
            GenreScreen(
                genres.first { it.id == genre }, landscape, region.stations.filter { genre in it.genres }, emptySet(), null, {}, { _, _ -> }, {}, {},
                genres = region.catalog.genres.sortedBy { it.order }, onGenre = { changes += it; genre = it },
            )
        }
    }

    private fun show(landscape: Boolean = false) = compose.setContent { Box(Modifier.fillMaxSize()) { Screen(landscape) } }
    private fun dial(): SemanticsNodeInteraction = compose.onNodeWithContentDescription("Жанр: ", substring = true)
    private fun says(text: String) = compose.onNodeWithContentDescription(text).assertExists()

    @Test fun `it says the genre and its place among those with stations`() {
        show()
        says("Жанр: Жанр 2, 2 из 11")
        val b = dial().getUnclippedBoundsInRoot()
        assertEquals(82f, b.height.value, 1f)
        val station = compose.onNodeWithText("Станция 2-1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$b over $station", b.bottom <= station.top)
        assertEquals("silent when it opens", 0, clicks.size)
    }

    @Test fun `a push past several genres clicks at each one and changes the stations once`() {
        show()
        dial().performTouchInput { swipe(center, center.copy(x = center.x - 150), 90) }
        compose.waitForIdle()
        assertEquals("$changes", 1, changes.size)
        val passed = (changes[0].drop(1).toInt() - 2).mod(11)
        assertTrue("$passed", passed > 1)
        assertEquals("one click for each, one more when it stands", List(passed) { DRUM_TICK } + STOP_TICK, clicks)
        compose.onNodeWithText("Станция ${changes[0].drop(1)}-1").assertIsDisplayed()
    }

    @Test fun `a press on the neighbour brings it, its stations begin from the first`() {
        show()
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipe(bottomCenter, center, 400) }
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipe(center, center.copy(y = center.y + 100), 400) }
        compose.waitForIdle()
        dial().performTouchInput { click(center.copy(x = center.x + 100)) }
        compose.waitForIdle()
        assertEquals(listOf("g3"), changes)
        assertEquals(listOf(DRUM_TICK, STOP_TICK), clicks)
        compose.onNodeWithText("Станция 3-1").assertIsDisplayed()
    }

    @Test fun `up and down over it scrolls the stations, it goes away and comes back`() {
        show()
        dial().performTouchInput { swipe(center, center.copy(y = center.y - 400), 300) }
        compose.waitForIdle()
        assertTrue("away", dial().getUnclippedBoundsInRoot().bottom <= compose.onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot().top)
        assertTrue(changes.isEmpty() && clicks.isEmpty())
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipe(center, center.copy(y = center.y + 90), 400) }
        compose.waitForIdle()
        assertEquals("back", compose.onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot().top.value, dial().getUnclippedBoundsInRoot().top.value, 0.5f)
    }

    @Test fun `for the reader it has the next and the previous`() {
        show()
        fun act(name: String) {
            val node = dial().fetchSemanticsNode()
            compose.runOnIdle { node.config.getOrNull(SemanticsActions.CustomActions)!!.first { it.label == name }.action() }
            compose.waitForIdle()
        }
        act("предыдущий"); act("предыдущий")
        says("Жанр: Жанр 11, 11 из 11")
        act("следующий")
        assertEquals(listOf("g1", "g11", "g1"), changes)
    }

    @Test fun `a guest has the genres of its own, a changed country is silent`() {
        genre = "g3"
        show()
        compose.runOnIdle { guest = "fr" }
        compose.waitForIdle()
        says("Жанр: Жанр 3, 2 из 3")
        compose.runOnIdle { guest = "ge" }
        compose.waitForIdle()
        says("Жанр: Жанр 3, 1 из 1")
        dial().performTouchInput { swipe(center, center.copy(x = center.x - 150), 90) }
        compose.waitForIdle()
        assertTrue("$changes", changes.isEmpty())
        assertFalse(DRUM_TICK in clicks)
    }

    @Test @Config(qualifiers = "ru-w832dp-h384dp-land-mdpi")
    fun `on the side it is there too`() {
        show(landscape = true)
        dial().assertIsDisplayed().performTouchInput { click(center.copy(x = center.x - 100)) }
        compose.waitForIdle()
        assertEquals(listOf("g1"), changes)
    }

    @Test fun `turned with the phone it stands at the open genre, silent`() {
        val turn = StateRestorationTester(compose)
        turn.setContent { Screen() }
        compose.runOnIdle { genre = "g7" }
        compose.waitForIdle()
        turn.emulateSavedInstanceStateRestore()
        says("Жанр: Жанр 7, 7 из 11")
        assertTrue(clicks.isEmpty() && changes.isEmpty())
    }

    @Test fun `the word under the needle is lit, the neighbours are dim, in every theme`() {
        var light by mutableStateOf(DialLight.AMBER)
        compose.setContent { CompositionLocalProvider(LocalDialLight provides light) { Screen() } }
        for ((palette, l) in UiPalette.entries.map { it to DialLight.AMBER } + (UiPalette.GREEN to DialLight.GREEN)) {
            compose.runOnIdle { ThemePalette.current = palette; light = l }
            compose.waitForIdle()
            val b = compose.onRoot().captureToImage().asAndroidBitmap()
            val c = DialColors.of(palette, l)
            val at = dial().getUnclippedBoundsInRoot()
            val y = at.top.value.toInt() + 18..at.top.value.toInt() + 44
            assertTrue("$palette $l: the word", b.has(c.words, 150..234, y))
            assertFalse("$palette $l: the neighbour", b.has(c.words, 250..340, y))
            assertTrue("$palette $l: the needle", b.has(c.needle, 190..194, at.top.value.toInt() + 50..at.top.value.toInt() + 70))
        }
    }

    private fun Bitmap.has(color: Int, x: IntRange, y: IntRange) = x.any { i -> y.any { j -> getPixel(i, j).let { p -> listOf(16, 8, 0).all { s -> kotlin.math.abs(((p shr s) and 0xFF) - ((color shr s) and 0xFF)) < 12 } } } }

    @Test fun `back leads where it led from the genre before`() {
        val s = BackStack().open(Destination.Genre("rock"))
        assertEquals(listOf<Destination>(Destination.Genre("jazz")), s.changeGenre("jazz").entries)
        val guest = s.openGuest("fr")
        assertEquals(listOf(Destination.Guest("fr"), Destination.Genre("jazz")), guest.changeGenre("jazz").entries)
        assertEquals(guest.back(), guest.changeGenre("jazz").back())
        assertEquals("nothing to change", BackStack(), BackStack().changeGenre("jazz"))
    }
}
