package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import app.smradio.playback.rec.RecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The lyrics on the car screen: big, as many lines as there is room for, nothing to read but them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w891dp-h411dp-land")
class CarLyricsTest {
    @get:Rule val compose = createComposeRule()

    private val station = Station(id = "s", name = "KDAY", genres = listOf("g"), streams = listOf(Stream("http://x")))
    private val catalog = Catalog(genres = listOf(Genre("g", "Pop", "Поп")), stations = listOf(station))
    private val words = LyricsState(
        song = Song("Sash!", "Stay"),
        lyrics = Lyrics(List(12) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false),
    )
    private val offsets = mutableListOf<Long>()
    private val shifts = mutableListOf<Long>()
    private var exits = 0
    private var textOpen by mutableStateOf(false)

    @Composable private fun Car(landscape: Boolean, lyrics: CarLyrics?) = CarScreen(
        catalog = catalog, favorites = setOf("s"), ui = PlayerUi(stationId = "s", stationName = "KDAY", track = "Sash! - Stay"),
        regions = emptyList(), regionId = "la", onRegion = {},
        onPlay = { _, _ -> }, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onExit = { exits++ },
        landscape = landscape, rec = RecState(), onRec = {}, onRecs = {}, lyrics = lyrics,
        textOpen = textOpen, onText = { textOpen = it },
    )

    private fun lyrics(state: LyricsState = words, position: Long? = 20_500) = CarLyrics(
        state = state, offsetMs = 0, position = { position }, playing = { true }, onShift = { shifts += it }, onSetOffset = { offsets += it },
    )

    private fun show(landscape: Boolean = true, lyrics: CarLyrics? = lyrics()) {
        compose.mainClock.autoAdvance = false
        compose.setContent { Car(landscape, lyrics) }
        run(300)
    }

    private fun run(ms: Int) = repeat(ms / 16) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun open() { compose.onNodeWithText("♪ ТЕКСТ").performClick(); run(1_500) }
    /** the key of the lyrics is found whole, not by the word inside it */
    private fun box(t: String): DpRect = compose.onNode(labelled(t), useUnmergedTree = t != "♪ ТЕКСТ").getUnclippedBoundsInRoot()
    private fun gone(t: String) = compose.onNodeWithText(t).assertDoesNotExist()

    @Test fun `the button is there only when a text is found`() {
        show(lyrics = lyrics(LyricsState(song = words.song, notFound = true)))
        gone("♪ ТЕКСТ")
    }

    @Test fun `the text takes the place of the stations, the clock and the buttons stay`() {
        show()
        val play = box("▶")
        open()
        val right = compose.onRoot().getUnclippedBoundsInRoot().right
        compose.onNodeWithText("Line 5").assertIsDisplayed()
        gone("ИЗБРАННОЕ")
        assertTrue("in the left block", box("Line 5").left < right / 3)
        compose.onNodeWithTag("landscape-clock", useUnmergedTree = true).assertIsDisplayed()
        assertEquals("nothing moves", play, box("▶"))
    }

    /** the song stands at the sixth line, so that a tap has an exact answer */
    private fun standing(lines: Int = 12, at: Long = 20_500) = CarLyrics(
        state = LyricsState(song = words.song, lyrics = Lyrics(List(lines) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false)),
        offsetMs = 0, position = { at }, playing = { false }, onShift = { shifts += it }, onSetOffset = { offsets += it },
    )

    /** three and more lines away from the sung one: seen, and a tap says it is the one being sung */
    private fun farLinesWork() {
        run(5_000)
        gone("−5")
        for (i in 2..8) compose.onNodeWithText("Line $i").assertIsDisplayed()
        offsets.clear()
        compose.onNodeWithText("Line 8").performClick()
        compose.onNodeWithText("Line 2").performClick()
        assertEquals(listOf(32_000L - 20_500, 8_000L - 20_500), offsets)
    }

    private fun farLinesWorkAlways(landscape: Boolean) {
        show(landscape, standing())
        open()
        farLinesWork()
        compose.onNodeWithText("Line 5").performTouchInput { swipeUp(startY = 0f, endY = -120f, durationMillis = 300) }
        // the pause after a scroll by hand is counted by the clock of the phone, not by that of the test
        Thread.sleep(5_200)
        run(1_500)
        farLinesWork()
    }

    @Test fun `every line in sight is shown and can be tapped, after a scroll by hand too`() = farLinesWorkAlways(landscape = true)

    @Config(qualifiers = "ru-w411dp-h891dp-port")
    @Test fun `in portrait every line in sight is shown and can be tapped, after a scroll by hand too`() = farLinesWorkAlways(landscape = false)

    private fun lastLinesOverButtons(landscape: Boolean) {
        show(landscape, standing(lines = 40, at = 39 * 4_000L + 500))
        open()
        val buttons = box("−5")
        assertTrue("${box("Line 39")} over $buttons", box("Line 39").bottom <= buttons.top)
    }

    @Test fun `the end of the song comes up over the timing buttons`() = lastLinesOverButtons(landscape = true)

    @Config(qualifiers = "ru-w411dp-h891dp-port")
    @Test fun `in portrait the end of the song comes up over the timing buttons`() = lastLinesOverButtons(landscape = false)

    @Config(qualifiers = "ru-w411dp-h891dp-port")
    @Test fun `a tap between the timing buttons does not reach the line under them`() {
        show(landscape = false, lyrics = standing(lines = 40))
        open()
        val left = box("−5")
        val gap = (left.right + box("−0,5").left) / 2
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(gap.toPx(), ((left.top + left.bottom) / 2).toPx())) }
        run(300)
        assertEquals(emptyList<Long>(), offsets)
    }

    @Test fun `the letters are a quarter bigger than on the lyrics page`() {
        show()
        open()
        val out = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Line 6").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(out) }
        val size = out.single().layoutInput.style.fontSize.value
        assertTrue("$size", size in 17f * 1.25f..17f * 1.31f)
    }

    @Test fun `on pause the sung line is in sight too`() {
        val long = LyricsState(song = words.song, lyrics = Lyrics(List(40) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false))
        show(lyrics = CarLyrics(state = long, offsetMs = 0, position = { 120_500 }, playing = { false }, onShift = {}, onSetOffset = {}))
        open()
        compose.onNodeWithText("Line 30").assertIsDisplayed()
    }

    @Test fun `nothing of the reading page is there`() {
        show()
        open()
        for (t in listOf("⧉ КОПИЯ", "Аа ПЕРЕВОД", "▶ СЛУШАТЬ", "Текст песни")) gone(t)
    }

    @Test fun `the timing buttons are big and hide in four seconds, a tap on a line brings them back`() {
        show()
        open()
        assertTrue("${box("−5").height}", box("−5").height >= 48.dp)
        compose.onNodeWithText("+0,5").performClick()
        assertEquals(listOf(500L), shifts)
        run(5_000)
        gone("−5")
        compose.onNodeWithText("Line 6").performClick()
        run(300)
        assertEquals(1, offsets.size)
        assertEquals(3_500f, offsets[0].toFloat(), 1_500f)
        compose.onNodeWithText("−5").assertIsDisplayed()
    }

    @Test fun `the way out of the open lyrics is out of the car, the stations do not come between`() {
        show()
        open()
        compose.onNodeWithText("‹ ВЫХОД").performClick()
        run(300)
        assertEquals(1, exits)
        assertTrue("still open for the lyrics page", textOpen)
        gone("ИЗБРАННОЕ")
    }

    @Test fun `the button closes the lyrics and shows the stations`() {
        show()
        open()
        compose.onNodeWithText("♪ ТЕКСТ").performClick()
        run(300)
        compose.onNodeWithText("ИЗБРАННОЕ").assertIsDisplayed()
        assertEquals(0, exits)
    }

    @Test fun `opened with the lyrics it has them in the first frame`() {
        textOpen = true
        compose.mainClock.autoAdvance = false
        compose.setContent { Car(true, lyrics()) }
        compose.onNodeWithText("Line 5").assertExists()
        gone("ИЗБРАННОЕ")
    }

    @Test fun `the next song without a text keeps the page, the stations do not come by themselves`() {
        var now by mutableStateOf(words)
        compose.mainClock.autoAdvance = false
        compose.setContent { Car(true, lyrics(now)) }
        run(300)
        open()
        val next = Song("Drake", "Nokia")
        now = LyricsState(song = next, loading = true)
        run(300)
        compose.onNodeWithText("Ищу текст…").assertIsDisplayed()
        now = LyricsState(song = next, notFound = true)
        run(300)
        compose.onNodeWithText("Текста этой песни нет").assertIsDisplayed()
        gone("ИЗБРАННОЕ")
        // the key says that there is none, and still closes the page
        compose.onNodeWithText("ТЕКСТ").assertIsDisplayed().performClick()
        run(300)
        compose.onNodeWithText("ИЗБРАННОЕ").assertIsDisplayed()
    }

    @Test fun `with an unknown place every line is there to be tapped`() {
        show(lyrics = lyrics(position = null))
        open()
        for (i in 0..3) compose.onNodeWithText("Line $i").assertExists()
    }

    @Config(qualifiers = "ru-w411dp-h891dp-port")
    @Test fun `in portrait the same in one column`() {
        show(landscape = false)
        open()
        compose.onNodeWithText("Line 5").assertIsDisplayed()
        gone("ИЗБРАННОЕ")
        assertTrue("over the player", box("Line 5").bottom < box("▶").top)
    }

    @Config(qualifiers = "ru-w560dp-h320dp-land")
    @Test fun `on a very low screen the buttons are not cut`() {
        show()
        val right = compose.onRoot().getUnclippedBoundsInRoot()
        val button = box("♪ ТЕКСТ")
        assertTrue("$button", button.right <= right.right && button.bottom <= box("▶").top + 0.5.dp)
        assertTrue("beside ЗАПИСИ", button.left >= box("ЗАПИСИ").right - 0.5.dp)
    }
}
