package app.smradio.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.RecOffsets
import app.smradio.lyrics.Song
import app.smradio.playback.rec.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The text is put right along the recording the window "send" is open for, and no other one (D-255). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class WordsPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val store = object : RecOffsets {
        val kept = mutableMapOf("1" to 3_000L)
        override fun all() = kept.toMap()
        override fun save(recordingId: String, offsetMs: Long) { kept[recordingId] = offsetMs }
        override fun remove(recordingIds: Set<String>) { kept -= recordingIds }
    }
    private val listen = ListenViewModel(store)
    private val second = Recording(id = "2", uri = "content://x/2", fileName = "b.m4a", title = "Song", artist = "Somebody", stationName = "KJLH", timeMs = 0, durationSec = 180, sizeBytes = 1)
    private var ui = SendUi(second, step = SendUi.Step.SYNC, playing = true, words = RecText(Song("Somebody", "Song"), Lyrics(List(8) { LrcLine(it * 5_000L, "Line $it") }, null, false), null))
    private val done = mutableListOf<String>()

    private fun open() = compose.setContent {
        val offsets by listen.offsets.collectAsState()
        WordsPage(ui.page, 12_000, WordsActions({ 12_000L }, { done += "play" }, { done += "seek ${it / 1000}" }, { done += "back" }), offsets[ui.rec.id] ?: 0, { listen.shift(ui.rec.id, it) }, { listen.set(ui.rec.id, it) }, landscape = false)
    }

    @Test fun `the buttons and the sung line move this recording only`() {
        // stopped: a clock that goes on would add its own milliseconds
        ui = ui.copy(playing = false)
        open()
        compose.onNodeWithText("KJLH", substring = true).assertIsDisplayed()
        compose.onNodeWithText("+0,5", substring = true).performClick()
        assertEquals(mapOf("1" to 3_000L, "2" to 500L), store.kept)
        compose.onNodeWithText("Line 4").performClick()
        assertEquals("the line sung now", 8_000L, store.kept["2"])
        compose.onNodeWithText("Line 1").performTouchInput { longClick() }
        assertEquals("held as well", -7_000L, store.kept["2"])
        assertEquals(3_000L, store.kept["1"])
    }

    @Test fun `the way back is a button, and the one of the phone does the same`() {
        open()
        compose.onNodeWithText("‹ НАЗАД К ВИДЕО").performClick()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(listOf("back", "back"), done)
        assertTrue("no other way out", compose.onAllNodesWithText("˅").fetchSemanticsNodes().isEmpty())
    }

    @Test fun `it can be stopped`() {
        open()
        compose.onNodeWithContentDescription("Пауза").performClick()
        assertEquals(listOf("play"), done)
    }
}
