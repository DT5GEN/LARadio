package app.smradio.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The one top line of the screens with "back": level with the camera, nothing under it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class ScreenHeaderTest {
    @get:Rule val compose = createComposeRule()

    private val camera = IntRect(183, 0, 201, 27)
    private var backs = 0
    private val played = mutableListOf<String>()

    private fun show(fontScale: Float = 1f, cut: IntRect? = camera, content: @Composable () -> Unit) = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale), LocalCameraRects provides listOfNotNull(cut), content = content)
    }

    private fun node(text: String): SemanticsNodeInteraction = compose.onNodeWithText(text, substring = true)
    private fun box(text: String): DpRect = node(text).getUnclippedBoundsInRoot()
    private val back get() = box("НАЗАД")
    private val DpRect.middle get() = (top + bottom) / 2

    @Test fun `back and the title stand in one line at the top, left of the camera`() {
        show { ScreenHeader("Записи", { backs++ }, end = { Text("196") }) }
        val title = box("Записи")
        assertEquals("one line", back.middle.value, title.middle.value, 1.5f)
        assertTrue("at the top: $back", back.top <= 1.dp)
        assertTrue("right of back", title.left >= back.right)
        assertTrue("left of the camera: $title", title.right <= 183.dp)
        assertTrue("the count is right of the camera", box("196").left >= 201.dp && box("196").right <= 384.dp)
        assertTrue("easy to hit: ${back.height}", back.height >= 48.dp)
        node("НАЗАД").performClick()
        assertEquals(1, backs)
    }

    @Test fun `the title Настройки fits beside the camera`() {
        show { ScreenHeader("Настройки", {}) }
        assertTrue("${box("Настройки")}", box("Настройки").right <= 183.dp && back.top <= 1.dp)
    }

    @Test fun `a long title goes under the camera`() {
        show { ScreenHeader("Правила для стран", {}) }
        assertTrue(back.top >= 27.dp)
        assertTrue(box("Правила для стран").right <= 384.dp)
    }

    @Test fun `with a big system font nothing lies under the camera or leaves the screen`() {
        show(fontScale = 2f) { ScreenHeader("Настройки", {}, end = { Text("196") }) }
        for (b in listOf(back, box("Настройки"), box("196"))) {
            assertTrue("$b", b.top >= 27.dp || b.right <= 183.dp || b.left >= 201.dp)
            assertTrue("$b", b.right <= 384.dp)
        }
        assertTrue(box("Настройки").right <= box("196").left)
    }

    private val recs = (1..196).map { Recording("$it", "file:///$it.mp3", "$it.mp3", "Song $it", "Artist", "s", "Station", listOf("rock"), 1, 10, 200) }

    private fun showRecordings() = show {
        RecordingsScreen(
            recs = recs, genres = listOf(app.smradio.data.Genre("rock", "Rock", "Рок", 1)), play = RecPlayState(), landscape = false, onBack = { backs++ },
            onPlay = { _, _ -> }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {},
            onSchedule = {}, onLyrics = {}, shuffle = false, onShuffle = {},
        )
    }

    @Test fun `a long press chooses a recording also while the playing one keeps redrawing the list`() {
        var play by mutableStateOf(RecPlayState(id = "9", playing = true))
        show {
            RecordingsScreen(
                recs = recs.take(9), genres = emptyList(), play = play, showPlayer = false, landscape = false, onBack = {},
                onPlay = { r, _ -> played += r.id }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {}, onSchedule = null,
            )
        }
        val row = compose.onNodeWithText("Song 8")
        row.performTouchInput { down(center) }
        repeat(8) {
            play = play.copy(posMs = play.posMs + 100)
            compose.waitForIdle()
            row.performTouchInput { advanceEventTime(100); move() }
            compose.mainClock.advanceTimeBy(100)
        }
        row.performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithText("Выбрано: 1").assertExists()
        assertEquals(emptyList<String>(), played)
    }

    @Test fun `the list of recordings starts high`() {
        showRecordings()
        val top = compose.onNodeWithText("Song 1").getUnclippedBoundsInRoot().top
        assertTrue("the first row at $top", top < 200.dp)
    }

    @Test fun `choosing recordings takes the same line and does not move the list`() {
        showRecordings()
        val before = compose.onNodeWithText("Song 3").getUnclippedBoundsInRoot().top
        compose.onNodeWithText("Song 1").performTouchInput { longClick() }
        compose.waitForIdle()
        for (t in listOf("Выбрано: 1", "ВСЕ", "ОТПРАВИТЬ")) {
            val b = compose.onNodeWithText(t, substring = t == "ОТПРАВИТЬ").getUnclippedBoundsInRoot()
            assertTrue("$t in the top line: $b", b.bottom <= 49.dp && b.right <= 384.dp)
        }
        assertEquals(before.value, compose.onNodeWithText("Song 3").getUnclippedBoundsInRoot().top.value, 0.5f)
        assertTrue("inside the screen", compose.onNodeWithText("ОТПРАВИТЬ", substring = true).getUnclippedBoundsInRoot().right <= compose.onRoot().getUnclippedBoundsInRoot().right)
        compose.onNodeWithText("✕").performClick()
        compose.waitForIdle()
        assertTrue(back.top <= 1.dp)
        assertEquals("✕ only ends the choice", 0, backs)
    }
}
