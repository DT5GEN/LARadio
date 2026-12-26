package app.smradio.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "МАШИНА" under the upright text: a phone in the car often stands upright, and the letters there are bigger (25.12). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-port")
class LyricsCarButtonTest {
    @get:Rule val compose = createComposeRule()

    private val state = LyricsState(song = Song("Sash!", "Stay"), lyrics = Lyrics(List(6) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false))
    private var cars = 0

    private fun show(landscape: Boolean = false, car: Boolean = true, listen: Boolean = false, reader: Boolean = false, font: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
            LyricsScreen(
                state = state, offsetMs = 0, position = { 2_000 }, playing = { false }, landscape = landscape,
                onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {}, translation = TranslationState("ru"),
                listenFrom = if (listen) "KROQ" else null, reader = reader, onCar = if (car) ({ cars++ }) else null,
            )
        }
    }

    private fun gone(t: String) = compose.onNodeWithText(t).assertDoesNotExist()
    private fun box(t: String) = compose.onNodeWithText(t).getUnclippedBoundsInRoot()

    @Test fun `it stands in the row of the copy and leads to the car`() {
        show()
        val car = box("МАШИНА")
        val copy = box("⧉ КОПИЯ")
        assertEquals("one row", copy.top.value, car.top.value, 0.6f)
        assertEquals("one height", copy.bottom.value, car.bottom.value, 0.6f)
        assertEquals("one width", (copy.right - copy.left).value, (car.right - car.left).value, 1.1f)
        compose.onNodeWithText("МАШИНА").assertIsDisplayed().performClick()
        assertEquals(1, cars)
    }

    @Test fun `the translation takes its place and gives it back`() {
        show()
        compose.onNodeWithText("Аа ПЕРЕВОД").performClick()
        gone("МАШИНА")
        compose.onNodeWithText("Аа").performClick()
        compose.onNodeWithText("МАШИНА").assertIsDisplayed()
    }

    @Test fun `a text read while its song sounds has it too`() {
        show(reader = true)
        compose.onNodeWithText("МАШИНА").assertIsDisplayed()
    }

    @Test fun `a text of another song has none`() {
        show(reader = true, car = false)
        gone("МАШИНА")
    }

    @Test
    @Config(qualifiers = "ru-w832dp-h384dp-land")
    fun `on the side there is the one in the column`() {
        show(landscape = true)
        gone("МАШИНА")
    }

    /** which of [labels] is on the screen, whole and in one line */
    private fun whole(vararg labels: String): String {
        val label = labels.single { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
        val l = out.single()
        assertFalse("$label is cut", l.didOverflowWidth || l.didOverflowHeight)
        assertTrue("$label is wider than its button", l.multiParagraph.intrinsics.maxIntrinsicWidth <= l.size.width + 0.5f)
        return label
    }

    private fun row(listen: Boolean): List<String> = listOfNotNull(
        whole("⧉ КОПИЯ", "КОПИЯ", "⧉"), whole("Аа ПЕРЕВОД", "ПЕРЕВОД", "Аа"),
        if (listen) whole("▶ СЛУШАТЬ", "СЛУШАТЬ", "▶") else null, whole("МАШИНА"),
    )

    @Test fun `the usual phone has the full words`() {
        show()
        assertEquals(listOf("⧉ КОПИЯ", "Аа ПЕРЕВОД", "МАШИНА"), row(listen = false))
    }

    @Test fun `with the recording the row is shorter but whole`() {
        show(listen = true)
        row(listen = true)
    }

    @Test
    @Config(qualifiers = "ru-w320dp-h640dp-port")
    fun `a narrow phone with big letters`() {
        show(font = 1.3f)
        row(listen = false)
    }

    @Test
    @Config(qualifiers = "ru-w320dp-h640dp-port")
    fun `a narrow phone with big letters and the recording`() {
        show(listen = true, font = 1.3f)
        row(listen = true)
    }
}
