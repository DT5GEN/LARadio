package app.smradio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import app.smradio.lyrics.TappedClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The lyrics page in landscape, read like karaoke from 80-90 cm in the car (INBOX-5); portrait stays as it was. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w640dp-h340dp-land")
class LyricsLandscapeTest {
    @get:Rule val compose = createComposeRule()

    private val line = "Ти одна, душу загубила десь на хмарі"
    private val state = LyricsState(
        song = Song("KAZKA", "Нічна"),
        lyrics = Lyrics(lines = listOf(LrcLine(1_000, line), LrcLine(5_000, "Ти сама")), plain = null, instrumental = false),
    )

    private val offsets = mutableListOf<Long>()

    private fun show(landscape: Boolean) = compose.setContent {
        LyricsScreen(
            state = state, offsetMs = 0, position = { 2_000 }, playing = { true }, landscape = landscape,
            onShift = {}, onSetOffset = { offsets += it }, onRetry = {}, onBack = {},
        )
    }

    private val tapHint = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(app.smradio.R.string.lyrics_tap_hint)

    private fun text(t: String): DpRect = compose.onNodeWithText(t, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun `the title and the song share one line, the song in bigger letters`() {
        show(landscape = true)
        val title = text("Текст песни")
        val song = text("KAZKA — Нічна")
        assertTrue("same line", song.top < title.bottom && song.bottom > title.top)
        assertTrue("after the title", song.left > title.right)
        assertTrue("bigger than the old 13 sp", song.bottom - song.top >= title.bottom - title.top - 8f.toDp())
    }

    @Test fun `the text stands further from the left edge`() {
        show(landscape = true)
        val width = compose.onRoot().getUnclippedBoundsInRoot().right
        val indent = text(line).left - text("Текст песни").left
        assertTrue("indent $indent of $width", indent >= width * 0.11f)
    }

    @Test fun `the controls show when the page opens`() {
        show(landscape = true)
        compose.onNodeWithText("−5").assertIsDisplayed()
        compose.onNodeWithText("⧉ КОПИЯ").assertIsDisplayed()
    }

    @Test fun `the hint over the text hides with the buttons`() {
        compose.mainClock.autoAdvance = false
        show(landscape = true)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(tapHint).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText("−5").assertDoesNotExist()
        compose.onNodeWithText(tapHint).assertDoesNotExist()
    }

    // ---- bigger letters in landscape (22.12)

    private fun letters(t: String): Float {
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(t).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
        return out.single().layoutInput.style.fontSize.value
    }

    private fun showBig(landscape: Boolean, big: Boolean) = compose.setContent {
        LyricsScreen(
            state = state, offsetMs = 0, position = { 2_000 }, playing = { true }, landscape = landscape,
            onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {}, big = big,
        )
    }

    @Test fun `big letters in landscape are 18 percent bigger`() {
        showBig(landscape = true, big = true)
        assertEquals(17f * 1.18f, letters("Ти сама"), 0.1f)
    }

    @Test fun `usual letters stay as they were`() {
        showBig(landscape = true, big = false)
        assertEquals(17f, letters("Ти сама"), 0.01f)
    }

    @Test fun `portrait does not change`() {
        showBig(landscape = false, big = true)
        assertEquals(17f, letters("Ти сама"), 0.01f)
    }

    // ---- the times of the text do not fit the recording (No Doubt, 21.12)

    private val context get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun showRecording(durationMs: Long, position: Long? = 2_000, offsetMs: Long = 0, onPlace: ((Long) -> Unit)? = null) = compose.setContent {
        LyricsScreen(
            state = state, offsetMs = offsetMs, position = { position }, playing = { true }, landscape = false,
            onShift = {}, onSetOffset = { offsets += it }, onRetry = {}, onBack = {},
            listenFrom = "KDAY", listenDurationMs = durationMs, onPlace = onPlace,
            hints = LyricsHints(tap = LyricsHints.USES, listen = LyricsHints.USES),
        )
    }

    @Test fun `singing past the end of the recording is said, also after the hints are gone`() {
        showRecording(durationMs = 2_500)
        compose.onNodeWithText(context.getString(app.smradio.R.string.lyrics_times_off)).assertIsDisplayed()
    }

    @Test fun `an offset the listener has set is trusted - a station may cut the end of a song`() {
        showRecording(durationMs = 2_500, offsetMs = 400)
        compose.onNodeWithText(context.getString(app.smradio.R.string.lyrics_times_off)).assertDoesNotExist()
    }

    @Test fun `a text that fits its recording needs no words about it`() {
        showRecording(durationMs = 60_000)
        compose.onNodeWithText(context.getString(app.smradio.R.string.lyrics_times_off)).assertDoesNotExist()
    }

    @Test fun `in a recording from the middle a tap on the sung line is kept as its place`() {
        val placed = mutableListOf<Long>()
        showRecording(durationMs = 60_000, position = null, onPlace = { placed += it })
        compose.onNodeWithText("Ти сама").performClick()
        assertEquals(listOf(5_000L), placed)
    }

    /** the page is open and its controls have gone (their dust too) */
    private fun showHidden() {
        compose.mainClock.autoAdvance = false
        show(landscape = true)
        compose.mainClock.advanceTimeBy(7_000)
        gone("−5")
        gone("⧉ КОПИЯ")
    }

    private fun gone(t: String) = compose.onNodeWithText(t).assertDoesNotExist()

    @Test fun `the title hides with the buttons and the song moves to its place`() {
        compose.mainClock.autoAdvance = false
        show(landscape = true)
        compose.mainClock.advanceTimeBy(500)
        val left = text("Текст песни").left
        val top = text(line).top
        compose.mainClock.advanceTimeBy(7_000)
        gone("Текст песни")
        assertEquals(left.value, text("KAZKA — Нічна").left.value, 1.5f)
        assertEquals("the text stays where it was", top.value, text(line).top.value, 0.5f)
    }

    @Test fun `a tap on a line sets the timing at once and shows only the timing row`() {
        showHidden()
        val top = text("Ти сама").top
        compose.onNodeWithText("Ти сама").performClick()
        compose.mainClock.advanceTimeBy(600)
        // the position runs on by the real clock between its updates, hence the tolerance
        assertEquals(1, offsets.size)
        assertEquals(3_000f, offsets[0].toFloat(), 400f)
        compose.onNodeWithText("−5").assertIsDisplayed()
        gone("⧉ КОПИЯ")
        gone("Текст песни")
        assertEquals("the line stays under the finger", top.value, text("Ти сама").top.value, 0.5f)
        compose.mainClock.advanceTimeBy(5_000)
        gone("−5")
    }

    @Test fun `the timing buttons keep their row`() {
        showHidden()
        compose.onNodeWithText("Ти сама").performClick()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithText("−5").performClick()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithText("−5").assertIsDisplayed()
        gone("⧉ КОПИЯ")
    }

    @Test fun `scrolling shows everything and does not touch the timing`() {
        showHidden()
        compose.onNodeWithText("Ти сама").performTouchInput { swipeUp(startY = centerY, endY = centerY - 300f) }
        compose.mainClock.advanceTimeBy(600)
        for (t in listOf("−5", "⧉ КОПИЯ", "Текст песни")) compose.onNodeWithText(t).assertIsDisplayed()
        assertEquals(emptyList<Long>(), offsets)
        compose.mainClock.advanceTimeBy(7_000)
        gone("⧉ КОПИЯ")
    }

    private val song = List(40) { LrcLine(it * 4_000L, "Line $it") }
    private var place by mutableStateOf<Long?>(40_000L)
    private val shifts = mutableListOf<Long>()
    /** the page only shows the clock, it is kept by the view model */
    private var clock by mutableStateOf<TappedClock?>(null)

    private fun showSong(notes: NoteState? = null) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            LyricsScreen(
                state = state.copy(lyrics = Lyrics(lines = song, plain = null, instrumental = false)), offsetMs = 0, position = { place }, playing = { true },
                landscape = true, onShift = { shifts += it }, onSetOffset = { offsets += it }, onRetry = {}, onBack = {}, notes = notes,
                tap = LyricsTap(clock, heardAt = { 0 }, onTap = { _, at -> clock = TappedClock(at, 0) }, onShift = { clock = clock?.shifted(it) }),
            )
        }
    }

    /** the sung line is bold */
    private fun lit(t: String): Boolean {
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(t).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
        return out.single().layoutInput.style.fontWeight == FontWeight.Bold
    }

    @Test fun `the text following the song does not bring the buttons back`() {
        showSong()
        compose.mainClock.advanceTimeBy(7_000)
        gone("−5")
        val before = text("Line 13").top
        place = 48_000L
        repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            gone("−5")
            gone("⧉ КОПИЯ")
        }
        assertTrue("the text moved", text("Line 13").top < before - 20.dp)
    }

    @Test fun `the sung line stands at about a third of the height`() {
        showSong()
        compose.mainClock.advanceTimeBy(7_000)
        val share = text("Line 10").top / compose.onRoot().getUnclippedBoundsInRoot().bottom
        assertTrue("at $share", share in 0.28f..0.42f)
    }

    @Test fun `the text begins right under the song, the note buttons lie over it`() {
        place = null
        showSong(NoteState())
        compose.mainClock.advanceTimeBy(500)
        val top = text("Line 0").top
        compose.mainClock.advanceTimeBy(7_000)
        val gap = text("Line 0").top - text("KAZKA — Нічна").bottom
        assertTrue("gap $gap", gap <= 34.dp)
        assertEquals("the text stays where it was", top.value, text("Line 0").top.value, 0.5f)
    }

    @Test fun `with an unknown position the timing buttons move the clock started by a tap`() {
        place = null
        showSong()
        compose.mainClock.advanceTimeBy(7_000)
        compose.onNodeWithText("Line 2").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("the tapped line is lit", lit("Line 2") && !lit("Line 1"))
        compose.onNodeWithText("+5").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("the next line is lit", lit("Line 3") && !lit("Line 2"))
        assertEquals("the kept offset of the station is not touched", emptyList<Long>(), shifts)
    }

    @Config(qualifiers = "ru-w400dp-h800dp-port")
    @Test fun `portrait keeps the song under the title and the text at the edge`() {
        show(landscape = false)
        assertTrue(text("KAZKA — Нічна").top >= text("Текст песни").bottom - 1f.toDp())
        assertEquals(text("Текст песни").left.value, text(line).left.value, 3f)
    }

    private fun Float.toDp() = androidx.compose.ui.unit.Dp(this)

    private var translation by mutableStateOf(TranslationState("ru"))
    private val translated = mutableListOf<Int>()

    /** a text opened from "saved lyrics" */
    private fun showReader(landscape: Boolean) = compose.setContent {
        LyricsScreen(
            state = state, offsetMs = 0, position = { null }, playing = { false }, landscape = landscape,
            onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {}, reader = true,
            translation = translation, onToggleParagraph = { translated += it },
        )
    }

    @Test fun `a text opened for reading is not in the translation mode`() {
        showReader(landscape = false)
        compose.onNodeWithText("Аа ПЕРЕВОД").assertIsDisplayed()
        compose.onNodeWithText(line).performClick()
        assertEquals(emptyList<Int>(), translated)
        compose.onNodeWithText("Аа ПЕРЕВОД").performClick()
        compose.onNodeWithText(line).performClick()
        assertEquals(listOf(0), translated)
    }

    @Test fun `the buttons hide while reading too, also with the translation on`() {
        compose.mainClock.autoAdvance = false
        showReader(landscape = true)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("⧉ КОПИЯ").assertIsDisplayed()
        compose.onNodeWithText("Аа ПЕРЕВОД").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("⧉").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(7_000)
        gone("⧉")
    }

    @Test fun `while a paragraph is being translated the buttons stay`() {
        compose.mainClock.autoAdvance = false
        translation = TranslationState("ru", busy = setOf(0))
        showReader(landscape = true)
        compose.mainClock.advanceTimeBy(8_000)
        compose.onNodeWithText("⧉ КОПИЯ").assertIsDisplayed()
        translation = TranslationState("ru")
        compose.mainClock.advanceTimeBy(7_000)
        gone("⧉ КОПИЯ")
    }

    @Test fun `the sung line is lit from the first frame`() {
        compose.mainClock.autoAdvance = false
        show(landscape = true)
        assertEquals(FontWeight.Bold, weightOf(line))
    }

    private fun weightOf(t: String): FontWeight? {
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(t, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
        return out.single().layoutInput.style.fontWeight
    }
}
