package app.smradio.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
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

/** The magnifier in the recordings: a song is found while the user types, and the list goes on after it as usual. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp")
class RecordingsSearchTest {
    @get:Rule val compose = createComposeRule()

    private fun rec(id: String, artist: String, title: String, genre: String = "pop") =
        Recording(id, "file:///$id.mp3", "$id.mp3", title, artist, "s", "Хіт ФМ", listOf(genre), 1, 10, 200)

    private val recs = listOf(rec("1", "KAZKA", "Нічна"), rec("2", "No Doubt", "Don't Speak", "rock"), rec("3", "Бутырка", "Мы расстаёмся")) +
        (4..40).map { rec("$it", "Artist $it", "Song $it") }

    private var search by mutableStateOf<String?>(null)
    private val played = mutableListOf<Pair<String, Int>>()
    private var backs = 0

    private var pressBack: () -> Unit = {}

    private fun show(landscape: Boolean = false, withSearch: Boolean = true) = compose.setContent {
        val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        pressBack = { dispatcher?.onBackPressed() }
        RecordingsScreen(
            recs = recs, genres = listOf(Genre("pop", "Pop", "Поп", 1), Genre("rock", "Rock", "Рок", 2)), play = RecPlayState(), showPlayer = false,
            landscape = landscape, onBack = { backs++ }, onPlay = { r, list -> played += r.id to list.size }, onToggle = {}, onPrev = {}, onNext = {},
            onSeek = {}, onDelete = {}, onSchedule = {}, search = search, onSearch = if (withSearch) ({ search = it }) else null,
        )
    }

    private val lens get() = compose.onNodeWithContentDescription("Поиск по записям")
    private val field get() = compose.onNodeWithTag("rec-search")
    private fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `the magnifier is big enough and stands at the bottom right`() {
        show()
        val b = lens.getUnclippedBoundsInRoot()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue("$b", b.width >= 48.dp && b.height >= 48.dp)
        assertTrue("$b", b.right > root.right - 32.dp && b.bottom > root.bottom - 32.dp && b.bottom <= root.bottom)
    }

    @Test fun `the last recording can be scrolled out from under the magnifier`() {
        show()
        compose.onNodeWithTag("rec-list").performScrollToIndex(recs.lastIndex)
        assertTrue(compose.onNodeWithText("Song 40").getUnclippedBoundsInRoot().bottom < lens.getUnclippedBoundsInRoot().top)
    }

    @Test fun `what is typed is found in all recordings, whatever genre is chosen`() {
        show()
        compose.onNodeWithText("Поп").performClick()
        lens.performClick()
        field.performTextInput("speak doubt")
        assertEquals("speak doubt", search)
        assertTrue(has("Don't Speak"))
        assertFalse(has("Нічна"))
        assertFalse("the filters do not take part", has("ВСЕ ЖАНРЫ"))
    }

    @Test fun `a tap on a found recording plays it and the whole list goes on after it`() {
        show()
        lens.performClick()
        field.performTextInput("расстаемся")
        compose.onNodeWithText("Мы расстаёмся").performClick()
        assertEquals(listOf("3" to recs.size), played)
    }

    @Test fun `nothing found is said in words`() {
        show()
        lens.performClick()
        field.performTextInput("абракадабра")
        assertTrue(has("Ничего не нашлось"))
    }

    @Test fun `the cross clears the query, then closes the search`() {
        show()
        lens.performClick()
        field.performTextInput("kazka")
        compose.onNodeWithContentDescription("Очистить поиск").performClick()
        assertEquals("", search)
        assertTrue(has("Don't Speak"))
        compose.onNodeWithContentDescription("Очистить поиск").performClick()
        assertEquals(null, search)
        lens.assertExists()
    }

    @Test fun `back closes the search first and does not leave the screen`() {
        show()
        lens.performClick()
        field.performTextInput("kazka")
        compose.runOnUiThread { pressBack() }
        compose.waitForIdle()
        assertEquals(null, search)
        assertEquals(0, backs)
        assertTrue(has("ВСЕ ЖАНРЫ"))
    }

    @Test fun `an open search with its query comes back after a turn of the phone`() {
        search = "kazka"
        show(landscape = true)
        assertTrue(has("Нічна")); assertFalse(has("Don't Speak"))
        field.assertExists()
    }

    @Test fun `without the callback there is no magnifier`() {
        show(withSearch = false)
        lens.assertDoesNotExist()
    }
}
