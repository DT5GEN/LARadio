package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.smradio.R
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** The favourites of the country or of the whole world: two keys right after the heading. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h740dp-xhdpi")
class FavoritesWorldTest {
    @get:Rule val compose = createComposeRule()

    private fun st(id: String, region: String) = Station(id, "Станция $id", region, description = "поп", genres = listOf("pop"), streams = listOf(Stream("http://$id")))
    private val all = listOf(st("1", "ru"), st("2", "ru"), st("3", "kz"), st("4", "es"))
    private val tabs = listOf(Region("ru"), Region("kz"), Region("es"))
    private var hearts by mutableStateOf(setOf("1", "3"))
    private var world by mutableStateOf(false)
    private var open by mutableStateOf("ru")
    private var letters by mutableFloatStateOf(1f)
    private var language by mutableStateOf("ru")
    private var landscape by mutableStateOf(false)
    private val events = mutableListOf<String>()

    private fun show(car: Boolean = false) = compose.setContent {
        val here = LocalContext.current
        val config = android.content.res.Configuration(androidx.compose.ui.platform.LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(language)) }
        val context = here.createConfigurationContext(config)
        CompositionLocalProvider(LocalContext provides context, LocalResources provides context.resources, LocalDensity provides Density(LocalDensity.current.density, letters)) {
            val catalog = Catalog(regions = tabs, genres = listOf(Genre("pop", "Pop", "Поп", 1)), stations = all.filter { it.region == open })
            val everywhere = Everywhere(all, tabs.map { it.id }, world) { world = it; events += "world $it" }
            val play = { s: Station, list: List<Station> -> events += "play ${s.id} of ${list.map { it.id }}" }
            Box(Modifier.fillMaxSize().background(Bg).testTag("all")) {
                if (car) CarScreen(
                    catalog, hearts, PlayerUi(), tabs, open, { open = it }, play, {}, null, {}, {}, {}, landscape, app.smradio.playback.rec.RecState(), {}, {}, everywhere = everywhere,
                ) else HomeScreen(
                    catalog, tabs, open, { open = it; events += "region $it" }, hearts, null, landscape, {}, {}, {}, {}, { events += "countries" }, play,
                    { hearts = hearts - it; events += "heart $it" }, {}, everywhere = everywhere,
                )
            }
        }
    }

    private fun keys() = compose.onNodeWithContentDescription("Избранное: страна или весь мир")
    private fun state() = keys().fetchSemanticsNode().config[SemanticsProperties.StateDescription]
    private fun seen(t: String) = compose.onNodeWithText(t, substring = true).assertIsDisplayed()
    private fun gone(t: String) = compose.onNodeWithText(t, substring = true).assertDoesNotExist()

    @Test fun `the country first, a tap anywhere and it is the world`() {
        show()
        assertEquals("СТРАНА", state())
        seen("Станция 1"); gone("Станция 3")
        keys().performTouchInput { click(Offset(3f, 3f)) }
        assertEquals("ВЕСЬ МИР", state())
        seen("Станция 3"); seen("Казахстан · поп")
        keys().performTouchInput { click(Offset(width - 3f, height - 3f)) }
        assertEquals(listOf("world true", "world false"), events)
    }

    @Test fun `the whole words on a usual phone`() {
        show()
        for (t in listOf("СТРАНА", "ВЕСЬ МИР", "ВЫБРАТЬ СТРАНЫ")) compose.onNodeWithText(t, useUnmergedTree = true).assertExists()
    }

    @Test fun `next and previous go by the list it was started from`() {
        world = true
        show()
        compose.onNodeWithText("Станция 3").performTouchInput { click() }
        assertEquals(listOf("play 3 of [1, 3]"), events)
    }

    @Test fun `the finger finds the keys but not over the neighbours`() {
        show()
        val area = keys().getUnclippedBoundsInRoot()
        assertTrue("$area", area.height >= 47.5.dp)
        for (x in listOf(0.3f, 0.5f)) {
            compose.onNodeWithText("Станция 1").performTouchInput { click(Offset(width * x, 1f)) }
            compose.onNodeWithText("Казахстан", substring = true).performTouchInput { click(Offset(width * x, height - 1f)) }
            compose.runOnIdle { open = "ru" }; compose.waitForIdle()
        }
        assertEquals(emptyList<String>(), events.filter { it.startsWith("world") })
        assertEquals(2, events.count { it == "region kz" })
    }

    @Test fun `with hearts in one country there is nothing to choose, and the choice is kept`() {
        world = true
        show()
        compose.runOnIdle { hearts = setOf("1") }; compose.waitForIdle()
        keys().assertDoesNotExist(); seen("Станция 1")
        compose.runOnIdle { hearts = setOf("1", "4") }; compose.waitForIdle()
        assertEquals("ВЕСЬ МИР", state())
    }

    @Test fun `a country without hearts has the heading and the keys`() {
        hearts = setOf("3", "4")
        show()
        seen("ИЗБРАННОЕ"); assertEquals("СТРАНА", state()); gone("Станция 3")
        compose.runOnIdle { world = true }; compose.waitForIdle()
        seen("Станция 3"); seen("Станция 4")
    }

    @Test fun `choose countries stays where it was`() {
        hearts = setOf("1"); show()
        val link = compose.onNodeWithContentDescription("Выбрать страны")
        val before = link.getUnclippedBoundsInRoot()
        compose.runOnIdle { hearts = setOf("1", "3") }; compose.waitForIdle()
        val after = link.getUnclippedBoundsInRoot()
        assertEquals(before.top.value, after.top.value, 0.6f); assertEquals(before.right.value, after.right.value, 0.6f)
    }

    private fun everyLanguage() {
        show()
        val wrong = mutableListOf<String>()
        for (l in listOf("ru", "en", "es", "pt", "uk", "kk")) for (f in listOf(1f, 1.3f)) {
            language = l; letters = f; compose.waitForIdle()
            val title = compose.onNodeWithText(text(R.string.favorites), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val keys = compose.onNode(hasContentDescription(text(R.string.favorites_of))).getUnclippedBoundsInRoot()
            val link = compose.onNode(hasContentDescription(text(R.string.home_countries_say))).getUnclippedBoundsInRoot()
            if (keys.left < title.right || link.left < keys.right || link.right > 344.5.dp && qualifierWide || keys.right <= keys.left) wrong += "$l $f: $title $keys $link"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private val qualifierWide get() = compose.onNodeWithTag("all").getUnclippedBoundsInRoot().right <= 360.dp
    private fun text(id: Int): String {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        return app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }).getString(id)
    }

    @Test fun `nothing runs into another in any language`() = everyLanguage()

    @Test @Config(qualifiers = "ru-w320dp-h640dp-xhdpi")
    fun `on a narrow phone too`() = everyLanguage()

    @Test fun `in the car the same choice`() {
        show(car = true)
        keys().assertIsDisplayed()
        assertTrue(keys().getUnclippedBoundsInRoot().height >= 47.5.dp)
        gone("Станция 3")
        keys().performTouchInput { click() }
        seen("Станция 3")
        assertEquals("the tab and the line under the name", 2, compose.onAllNodesWithText("Казахстан", substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("Станция 3").performTouchInput { click() }
        assertEquals("play 3 of [1, 3]", events.last())
    }

    @Test fun `the whole words in the car where there is room, and nothing over the edge`() {
        show(car = true)
        compose.onNodeWithText("ВЕСЬ МИР", useUnmergedTree = true).assertExists()
        val wrong = mutableListOf<String>()
        for (l in listOf("ru", "en", "es", "pt", "uk", "kk")) for (f in listOf(1f, 1.3f)) {
            language = l; letters = f; compose.waitForIdle()
            val keys = compose.onNode(hasContentDescription(text(R.string.favorites_of))).getUnclippedBoundsInRoot()
            val last = compose.onAllNodes(androidx.compose.ui.test.hasText(text(R.string.favorites_world)) or androidx.compose.ui.test.hasText(text(R.string.favorites_world_short)), useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
            if (keys.right > 348.5.dp || last.right > keys.right) wrong += "$l $f: $keys $last"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test @Config(qualifiers = "ru-w832dp-h384dp-land-xhdpi")
    fun `on the side the same choice`() {
        landscape = true; world = true
        show()
        assertEquals("ВЕСЬ МИР", state()); seen("Казахстан · поп")
    }

    /** to look at: with SHOTS set */
    @Test fun `pictures of it`() {
        val dir = System.getenv("SHOTS") ?: return
        show()
        for (p in UiPalette.entries) for (w in listOf(false, true)) {
            ThemePalette.current = p; world = w; compose.waitForIdle()
            java.io.File(dir, "world-$p-$w.png").outputStream().use { compose.onNodeWithTag("all").captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        ThemePalette.current = UiPalette.GREEN
    }
}
