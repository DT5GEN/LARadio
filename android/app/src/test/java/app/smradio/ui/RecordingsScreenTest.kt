package app.smradio.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.smradio.data.Genre
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Записи": filters by genre and station, playing, choosing several, deleting with a question first. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class RecordingsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val genres = listOf(Genre("pop", "Pop", "Поп", 1), Genre("rock", "Rock", "Рок", 2))
    private fun rec(id: String, title: String, station: String, genre: String) =
        Recording(id, "file:///$id.mp3", "$id.mp3", title, "Artist", "s-$station", station, listOf(genre), 1, 10, 200)
    private val recs = listOf(rec("1", "Нічна", "Хіт ФМ", "pop"), rec("2", "Smells", "KROQ", "rock"), rec("3", "Плакала", "Хіт ФМ", "pop"))

    private val played = mutableListOf<Pair<String, List<String>>>()
    private val deleted = mutableListOf<String>()
    private var toggles = 0

    private fun show(list: List<Recording> = recs, play: RecPlayState = RecPlayState()) = compose.setContent {
        RecordingsScreen(
            recs = list, genres = genres, play = play, landscape = false, onBack = {},
            onPlay = { r, shown -> played += r.id to shown.map { it.id } }, onToggle = { toggles++ }, onPrev = {}, onNext = {}, onSeek = {},
            onDelete = { deleted += it.id }, onSchedule = {},
        )
    }

    private fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `with nothing saved it says how to save a song`() {
        show(emptyList())
        assertTrue(has("Нажми ● REC"))
    }

    @Test fun `a genre and a station narrow the list, a second tap clears them`() {
        show()
        compose.onNodeWithText("Рок").performClick()
        assertTrue(has("Smells")); assertFalse(has("Нічна"))
        compose.onNodeWithText("Рок").performClick()
        compose.onAllNodesWithText("Хіт ФМ").onFirst().performClick()
        assertTrue(has("Нічна")); assertTrue(has("Плакала")); assertFalse(has("Smells"))
    }

    @Test fun `a tap plays the song within the list as it is shown`() {
        show()
        compose.onNodeWithText("Поп").performClick()
        compose.onNodeWithText("Плакала").performClick()
        assertEquals(listOf("3" to listOf("1", "3")), played)
    }

    @Test fun `a long press starts choosing, taps add and the cross ends it`() {
        show()
        compose.onNodeWithText("Нічна").performTouchInput { longClick() }
        assertTrue(has("Выбрано: 1"))
        compose.onNodeWithText("Smells").performClick()
        assertTrue(has("Выбрано: 2"))
        assertTrue("choosing does not play", played.isEmpty())
        compose.onAllNodesWithText("✕").onFirst().performClick()
        assertFalse(has("Выбрано"))
    }

    @Test fun `delete asks first`() {
        show(listOf(recs[0]))
        compose.onNodeWithText("✕").performClick()
        assertTrue(has("Удалить запись?"))
        compose.onNodeWithText("ОТМЕНА").performClick()
        assertTrue(deleted.isEmpty())
        compose.onNodeWithText("✕").performClick()
        compose.onNodeWithText("УДАЛИТЬ").performClick()
        assertEquals(listOf("1"), deleted)
    }

    @Test fun `the song that plays has its own player`() {
        show(play = RecPlayState(id = "2", playing = false, posMs = 30_000, durMs = 200_000))
        assertTrue(has("Artist — Smells"))
        assertTrue(has("0:30"))
        compose.onNode(labelled("▶")).performClick()
        assertEquals(1, toggles)
    }
}
