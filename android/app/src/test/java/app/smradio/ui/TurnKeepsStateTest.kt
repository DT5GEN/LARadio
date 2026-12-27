package app.smradio.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import app.smradio.schedule.RecPlan
import app.smradio.schedule.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the listener has begun on a screen is still there after the phone is turned, and after it is turned back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-port")
class TurnKeepsStateTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    // ---- recordings

    private val genres = listOf(Genre("pop", "Pop", "Поп", 1), Genre("rock", "Rock", "Рок", 2))
    private fun rec(id: String, title: String, genre: String) =
        Recording(id, "file:///$id.mp3", "$id.mp3", title, "Artist", "s", "KROQ", listOf(genre), 1, 10, 200)
    private val recs = listOf(rec("1", "First", "pop"), rec("2", "Second", "rock"), rec("3", "Third", "pop"))

    private fun recordings() = TurnedActivity(compose) { _, landscape ->
        RecordingsScreen(
            recs = recs, genres = genres, play = RecPlayState(), showPlayer = false, landscape = landscape, onBack = {},
            onPlay = { _, _ -> }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {}, onSchedule = {},
        )
    }.also { it.open() }

    @Test fun `the chosen recordings stay chosen`() {
        val phone = recordings()
        compose.onNodeWithText("First").performTouchInput { longClick() }
        compose.onNodeWithText("Third").performClick()
        phone.turn(landscape = true)
        assertTrue(has("Выбрано: 2"))
        phone.turn(landscape = false)
        assertTrue(has("Выбрано: 2"))
        compose.onNodeWithText("Third").performClick()
        assertTrue("the same ones, not just as many", has("Выбрано: 1"))
    }

    @Test fun `the chosen genre of the recordings stays`() {
        val phone = recordings()
        compose.onNodeWithText("Рок").performClick()
        phone.turn(landscape = true)
        assertTrue(has("Second") && !has("First"))
        phone.turn(landscape = false)
        assertTrue(has("Second") && !has("First"))
    }

    // ---- schedule

    private val catalog = Catalog(
        genres = genres,
        stations = listOf(Station(id = "power", name = "POWER 106", region = "la", genres = listOf("pop"), streams = listOf(Stream("http://power")))),
    )
    private val added = mutableListOf<RecPlan>()
    private val updated = mutableListOf<RecPlan>()

    private fun schedule(plans: List<RecPlan> = emptyList()) = TurnedActivity(compose) { _, landscape ->
        ScheduleScreen(
            plans = plans, catalog = catalog, tabs = listOf(Region("la", nameRu = "Лос-Анджелес")), playingRegion = "la", favorites = emptySet(),
            landscape = landscape, onBack = {}, onAdd = { added += it }, onDelete = {}, onToggle = {}, onUpdate = { updated += it },
        )
    }.also { it.open() }

    private fun save() = compose.onNodeWithText("СОХРАНИТЬ").performScrollTo().performClick()

    @Test fun `the form of a new recording keeps its station, length and repeat`() {
        val phone = schedule()
        compose.onNodeWithText("＋ НОВАЯ ЗАПИСЬ").performClick()
        compose.onNodeWithText("POWER 106").performClick()
        compose.onNodeWithText("90").performClick()
        compose.onNodeWithText("Каждый день").performClick()
        phone.turn(landscape = true)
        assertTrue(has("POWER 106") && has("Новая запись"))
        phone.turn(landscape = false)
        save()
        val plan = added.single()
        assertEquals("power", plan.stationId)
        assertEquals(90, plan.durationMin)
        assertEquals(Repeat.DAILY, plan.repeat)
    }

    @Test fun `the form of a plan keeps its start, also for a station that is not in the catalog any more`() {
        val later = (System.currentTimeMillis() / 60_000L + 7 * 60 + 13) * 60_000L
        val phone = schedule(listOf(RecPlan("p", "gone", "GONE FM", genres = listOf("rock"), startMs = later, durationMin = 60)))
        compose.onNodeWithText("GONE FM").performClick()
        phone.turn(landscape = true)
        phone.turn(landscape = false)
        save()
        val plan = updated.single()
        assertEquals("p", plan.id)
        assertEquals("gone", plan.stationId)
        assertEquals("GONE FM", plan.stationName)
        assertEquals(listOf("rock"), plan.genres)
        assertEquals(later, plan.startMs)
    }

    @Test fun `the open start picker stays open`() {
        val phone = schedule(listOf(RecPlan("p", "power", "POWER 106", startMs = System.currentTimeMillis() + 7_200_000, durationMin = 60)))
        compose.onNodeWithText("POWER 106").performClick()
        compose.onAllNodesWithText(":", substring = true).onFirst().performClick()
        assertTrue(has("ГОТОВО"))
        phone.turn(landscape = true)
        assertTrue(has("ГОТОВО"))
    }

    @Test fun `the drums of the picker stay as they were turned`() {
        val later = (System.currentTimeMillis() / 3_600_000L + 30) * 3_600_000L
        val phone = schedule(listOf(RecPlan("p", "power", "POWER 106", startMs = later, durationMin = 60)))
        compose.onNodeWithText("POWER 106").performClick()
        compose.onAllNodesWithText(":", substring = true).onFirst().performClick()
        compose.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)[2].performTouchInput { swipeUp(durationMillis = 400) }
        compose.waitForIdle()
        phone.turn(landscape = true)
        phone.turn(landscape = false)
        compose.onNodeWithText("ГОТОВО").performClick()
        save()
        assertNotEquals("the minutes were turned", later, updated.single().startMs)
        assertEquals("the hour was not", later / 3_600_000L, updated.single().startMs / 3_600_000L)
    }

    // ---- lyrics

    private val song = Song("Sash!", "Stay")
    private val words = Lyrics(List(6) { LrcLine(it * 4_000L, "Line $it") }, plain = null, instrumental = false)
    private var page by mutableStateOf(true)

    private fun lyricsPage() = TurnedActivity(compose) { _, landscape ->
        if (page) LyricsScreen(
            state = LyricsState(song = song, lyrics = words), offsetMs = 0, position = { null }, playing = { false }, landscape = landscape,
            onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {}, reader = true, listenFrom = "KROQ", translation = TranslationState("ru"),
        )
    }.also { it.open() }

    @Test fun `the translation stays on over a turn, a text opened anew is there to be read`() {
        val phone = lyricsPage()
        compose.onNodeWithText("Аа ПЕРЕВОД").performClick()
        assertTrue(has("⇄ ВСЁ"))
        phone.turn(landscape = true)
        assertTrue(has("⇄ ВСЁ"))
        phone.turn(landscape = false)
        assertTrue(has("⇄ ВСЁ"))
        compose.runOnIdle { page = false }
        compose.waitForIdle()
        compose.runOnIdle { page = true }
        compose.waitForIdle()
        assertTrue(has("Аа ПЕРЕВОД") && !has("⇄ ВСЁ"))
    }

    @Test fun `listening by paragraphs stays on over a turn`() {
        val phone = lyricsPage()
        assertTrue("no timing while reading", !has("+0,5"))
        compose.onNodeWithText("▶ СЛУШАТЬ").performClick()
        assertTrue(has("+0,5"))
        phone.turn(landscape = true)
        assertTrue(has("+0,5"))
        phone.turn(landscape = false)
        assertTrue(has("+0,5"))
    }

    private fun savedLyrics(vararg saved: SavedLyrics) = TurnedActivity(compose) { _, landscape ->
        SavedLyricsScreen(
            saved = saved.toList(), results = LyricsSearchState(), landscape = landscape, onSearch = {}, onOpenSaved = {}, onOpenHit = {},
            isSaved = { false }, onToggleSave = { _, _ -> }, onChoose = { _, _ -> }, onBack = {},
        )
    }.also { it.open() }

    @Test fun `the tab of the saved lyrics and what is typed stay`() {
        val phone = savedLyrics(SavedLyrics.of(song, words, 1))
        compose.onNodeWithText("ПОИСК В БАЗЕ").performClick()
        compose.onNodeWithText("Исполнитель", substring = true).performTextInput("Q")
        assertTrue(has("Введите хотя бы две буквы"))
        phone.turn(landscape = true)
        assertTrue(has("Введите хотя бы две буквы") && has("Q"))
        phone.turn(landscape = false)
        assertTrue(has("Введите хотя бы две буквы") && has("Q"))
    }

    @Test fun `the chosen kind of the saved lyrics stays`() {
        val phone = savedLyrics(SavedLyrics.of(song, words, 1), SavedLyrics.of(Song("KAZKA", "Плакала"), words, 1).copy(auto = true))
        compose.onNodeWithText("ИЗ ЗАПИСЕЙ · 1").performClick()
        phone.turn(landscape = true)
        assertTrue(has("Плакала") && !has("Stay"))
    }

    // ---- countries

    private val stationsAdded = mutableListOf<List<String>>()

    private fun countries() = TurnedActivity(compose) { _, landscape ->
        CountriesScreen(
            selected = listOf("la"), info = emptyMap(), state = emptyMap(), landscape = landscape, onBack = {}, onToggle = {}, onSync = {}, onSyncAll = {},
            userMsg = null, userBusy = false, onAddStation = { code, name, url, genre, freq -> stationsAdded += listOf(code, name, url, genre, freq) },
            onImport = { _, _ -> }, onClearMsg = {},
        )
    }.also { it.open() }

    private fun string(id: Int) = compose.activity.getString(id)

    @Test fun `the window of a new station stays open with what is typed`() {
        val phone = countries()
        compose.onNodeWithText(string(app.smradio.R.string.countries_add_station)).performClick()
        compose.onNodeWithText(string(app.smradio.R.string.station_name)).performTextInput("My FM")
        compose.onNodeWithText(string(app.smradio.R.string.station_url)).performTextInput("http://my.fm")
        phone.turn(landscape = true)
        assertTrue(has("My FM") && has("http://my.fm"))
        phone.turn(landscape = false)
        compose.onNodeWithText(string(app.smradio.R.string.save)).performClick()
        assertEquals(listOf("My FM", "http://my.fm"), stationsAdded.single().subList(1, 3))
    }

    @Test fun `the choice of a country for a file stays open`() {
        val phone = countries()
        compose.onNodeWithText(string(app.smradio.R.string.countries_import_file)).performClick()
        phone.turn(landscape = true)
        assertTrue(has(string(app.smradio.R.string.countries_import_pick)))
    }
}
