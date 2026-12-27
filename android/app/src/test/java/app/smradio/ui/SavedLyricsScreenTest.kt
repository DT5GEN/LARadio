package app.smradio.ui

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Тексты": the listener's own texts first, the texts of recordings by choice, each with its mark. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp")
class SavedLyricsScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun text(artist: String, title: String, auto: Boolean) =
        SavedLyrics.of(Song(artist, title, 200), Lyrics(emptyList(), "words", false), 1).copy(auto = auto)

    private val starred = mutableListOf<String>()
    private val chosen = mutableListOf<String>()
    private var results = LyricsSearchState()

    private fun show(vararg saved: SavedLyrics) = compose.setContent {
        SavedLyricsScreen(
            saved = saved.toList(), results = results, landscape = false, onSearch = {}, onOpenSaved = {}, onOpenHit = {},
            isSaved = { false }, onToggleSave = { s, _ -> starred += s.title }, onChoose = { s, _ -> chosen += s.title }, onBack = {},
        )
    }

    private fun has(t: String) = compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `own texts are shown first, those of recordings and all by choice`() {
        show(text("Rihanna", "Umbrella", false), text("KAZKA", "Нічна", true))
        assertTrue(has("Umbrella")); assertFalse(has("Нічна"))
        compose.onNodeWithText("ИЗ ЗАПИСЕЙ · 1").performClick()
        assertFalse(has("Umbrella")); assertTrue(has("Нічна")); assertTrue(has("из записи"))
        compose.onNodeWithText("☆").performClick()
        assertEquals(listOf("Нічна"), starred)
        compose.onNodeWithText("ВСЕ").performClick()
        assertTrue(has("Umbrella") && has("Нічна"))
    }

    @Test fun `the star in the search chooses that very text`() {
        results = LyricsSearchState(hits = listOf(app.smradio.lyrics.LyricsHit(Song("KAZKA", "Плакала"), null, Lyrics(emptyList(), "words", false))))
        show(text("KAZKA", "Нічна", true))
        compose.onNodeWithText("ПОИСК В БАЗЕ").performClick()
        compose.onNodeWithText("☆").performClick()
        assertEquals(listOf("Плакала"), chosen)
        assertEquals(emptyList<String>(), starred)
    }

    @Test fun `with texts of recordings only there is nothing to choose and they are shown`() {
        show(text("KAZKA", "Нічна", true))
        assertTrue(has("Нічна"))
        assertFalse(has("★ МОИ"))
    }

    @Test fun `where the texts come from is said once, at the bottom`() {
        show(text("Rihanna", "Umbrella", false))
        val line = compose.onNodeWithText("LRCLIB (", substring = true).getUnclippedBoundsInRoot()
        assertTrue("$line", line.top > compose.onNodeWithText("Umbrella").getUnclippedBoundsInRoot().bottom)
    }
}
