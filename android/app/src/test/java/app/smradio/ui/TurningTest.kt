package app.smradio.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.smradio.ai.AiConfig
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmRing
import app.smradio.alarm.AlarmTrouble
import app.smradio.alarm.AlarmVolume
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.ScanState
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
import app.smradio.playback.dsp.EqState
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.playback.rec.Recording
import app.smradio.schedule.RecPlan
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.LoadedPhoto
import app.smradio.text.UiText
import app.smradio.weather.City
import app.smradio.weather.TestWeather
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The phone is turned there and back on every screen. On the way the window may have any size, none at all too, and
 * each screen with the panel around it must live through that (crashes of 20.12 and 23.12).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w900dp-h900dp")
class TurningTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()

    private val station = Station(id = "s", name = "Хіт ФМ", genres = listOf("pop"), streams = listOf(Stream("http://x")))
    private val catalog = Catalog(genres = listOf(Genre("pop", "Pop", "Поп", 1), Genre("rock", "Rock", "Рок", 2)), stations = listOf(station))
    private val regions = listOf(Region("ua", nameRu = "Украина"), Region("ru", nameRu = "Россия"))
    private val weather = WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, glassOn = false, test = TestWeather(-17.0, 80, false))
    private val ui = PlayerUi(stationId = "s", stationName = "Хіт ФМ", track = "KAZKA - Плакала", info = UiText.Raw("128K · MP3"), isPlaying = true)
    private val recs = (1..30).map { Recording("$it", "file:///$it.mp3", "$it.mp3", "Song $it", "Artist $it", "s", "Хіт ФМ", listOf("pop"), 1, 10, 200) }

    private var size by mutableStateOf(DpSize(0.dp, 0.dp))
    private var landscape by mutableStateOf(false)
    private var panel by mutableStateOf(true)
    private var rec by mutableStateOf(RecState(canRecord = true))
    private var recPlay by mutableStateOf(RecPlayState())
    private lateinit var view: View

    @Composable private fun Framed(content: @Composable () -> Unit) {
        if (landscape) LandscapeShell(
            ui = ui, eqOn = true, rec = rec, onRec = {}, canBack = true, onBack = {}, onToggle = {}, onGoLive = {}, onPrev = {}, onNext = {},
            onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {}, lyricsReady = true, lyricsSynced = true,
            weather = { WeatherCorner(weather, {}, {}, WeatherSize.FAR) }, content = content,
        ) else PortraitScaffold(
            bottomBar = {
                if (panel) MiniPlayer(
                    ui = ui, recPlay = recPlay, onRecSeek = {}, onRecStop = {}, onToggle = {}, onGoLive = {}, onPrev = {}, onNext = {}, onOfficial = {},
                    eqOn = true, onEq = {}, rec = rec, onRec = {}, bufferedSec = MutableStateFlow(20), sleepEnd = MutableStateFlow(null), debug = false,
                    onLog = {}, lyricsReady = true, lyricsSynced = true, corner = { WeatherCorner(weather, {}, {}, WeatherSize.SMALL) },
                )
            },
            content = content,
        )
    }

    /** From portrait to landscape and back, over the sizes on the way; the activity is made anew at each turn. */
    private fun turn(framed: Boolean = true, prepare: () -> Unit = {}, screen: @Composable () -> Unit) {
        // the bars and the clocks move for ever: the test gives them frames, it does not wait until they stop
        compose.mainClock.autoAdvance = false
        val restoration = StateRestorationTester(compose)
        size = PHONES.first()
        restoration.setContent {
            view = LocalView.current
            // the screens that ask the phone itself how it lies are turned with the rest
            val lies = Configuration(LocalConfiguration.current).apply { orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
            CompositionLocalProvider(LocalConfiguration provides lies, LocalCameraRects provides if (landscape) emptyList() else listOf(IntRect(183, 0, 201, 27)), LocalPhoneState provides PhoneState(87)) {
                Box(Modifier.requiredSize(size)) { WithClock(shown = clockShown(landscape), brand = !landscape) { if (framed) Framed(screen) else screen() } }
            }
        }
        frames(30)
        prepare()
        for (phone in PHONES) for (lying in listOf(true, false)) {
            val to = if (lying) DpSize(phone.height, phone.width) else phone
            // the new frame first gets the old size, no size, or a part of it
            for (first in listOf(size, DpSize(0.dp, 0.dp), DpSize(1.dp, 1.dp), DpSize(to.width, 0.dp), DpSize(0.dp, to.height))) {
                at("$first, landscape $lying") {
                    size = first
                    landscape = lying
                    restoration.emulateSavedInstanceStateRestore()
                }
            }
            for (part in PARTS) {
                at("${to.width} x $part, landscape $lying") { size = DpSize(to.width, part.dp) }
                at("$part x ${to.height}, landscape $lying") { size = DpSize(part.dp, to.height) }
            }
            at("$to, landscape $lying") { size = to }
        }
    }

    private fun at(what: String, change: () -> Unit) = try {
        change()
        frames(2)
    } catch (e: IllegalArgumentException) {
        throw AssertionError(what, e)
    }

    private fun frames(count: Int) = repeat(count) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }

    private fun keyboard(height: Int) {
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height)).build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
        frames(2)
    }

    @Composable private fun Home() = HomeScreen(
        catalog = catalog, regions = regions, regionId = "ua", onRegion = {}, favorites = setOf("s"), currentId = "s", landscape = landscape,
        onGenre = {}, onSettings = {}, onCar = {}, onRecs = {}, onCountries = {}, onPlay = { _, _ -> }, onFavorite = {}, onOfficial = {},
    )

    @Test fun home() = turn { Home() }

    @Test fun `home while a song is recorded`() {
        rec = RecState(recording = true, canRecord = true, seconds = 12, title = "KAZKA - Плакала")
        turn { Home() }
    }

    @Test fun `home while a recording plays`() {
        recPlay = RecPlayState(id = "1", playing = true, posMs = 5_000, durMs = 200_000)
        turn { Home() }
    }

    private var search by mutableStateOf<String?>(null)

    @Composable private fun Recordings() = RecordingsScreen(
        recs = recs, genres = catalog.genres, play = RecPlayState(id = "1", playing = true, posMs = 5_000, durMs = 200_000), showPlayer = landscape,
        landscape = landscape, onBack = {}, onPlay = { _, _ -> }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {}, onSchedule = {},
        search = search, onSearch = { search = it },
    )

    @Test fun recordings() = turn { Recordings() }

    @Test fun `recordings with the search and the keyboard`() {
        search = "song"
        panel = false
        turn(prepare = { keyboard(300) }) { Recordings() }
    }

    @Test fun `recordings with the question before deleting`() = turn(prepare = {
        compose.onAllNodesWithText("✕").onFirst().performClick()
        frames(10)
        check(compose.onAllNodesWithText("Artist 1 — Song 1").fetchSemanticsNodes().isNotEmpty())
    }) { Recordings() }

    private val words = Lyrics(lines = List(20) { LrcLine(it * 4_000L, "Line $it of a rather long song") }, plain = null, instrumental = false)

    @Test fun `the page of a text`() = turn {
        LyricsScreen(
            state = LyricsState(song = Song("KAZKA", "Нічна"), lyrics = words), offsetMs = 0, position = { 20_000 }, playing = { true },
            landscape = landscape, onShift = {}, onSetOffset = {}, onRetry = {}, onBack = {},
        )
    }

    @Test fun `saved texts`() = turn(prepare = { keyboard(300) }) {
        SavedLyricsScreen(
            saved = List(20) { SavedLyrics.of(Song("Artist $it", "Song $it", 200), words, 1).copy(auto = it % 2 == 0) }, results = LyricsSearchState(),
            landscape = landscape, onSearch = {}, onOpenSaved = {}, onOpenHit = {}, isSaved = { false }, onToggleSave = { _, _ -> },
            onChoose = { _, _ -> }, onBack = {},
        )
    }

    @Test fun settings() = turn {
        SettingsScreen(
            settings = Settings(), sleepEnd = null, onQuality = {}, onBuffer = {}, onSleep = {}, onCrt = {}, onRecMode = {}, scan = ScanState(),
            onHealthScan = {}, onHideDead = {}, onScanNow = {}, onStopScan = {}, onDebug = {}, onOpenLog = {}, onShareLog = {}, onCountries = {},
            onAdmin = {}, onBack = {}, weather = { WeatherSettings(weather, {}, {}, {}, {}, onGlass = {}) },
        )
    }

    @Test fun equaliser() = turn { EqScreen(state = EqState(enabled = true), onChange = { _, _ -> }, onBack = {}, onCompare = {}) }

    @Test fun forecast() = turn { ForecastScreen(weather, onBack = {}) }

    @Test fun schedule() = turn {
        ScheduleScreen(
            plans = listOf(RecPlan("p", "s", "Хіт ФМ", startMs = System.currentTimeMillis() + 3_600_000, durationMin = 60)), catalog = catalog,
            tabs = regions, playingRegion = "ua", favorites = emptySet(), landscape = landscape, onBack = {}, onAdd = {}, onDelete = {}, onToggle = {},
            onUpdate = {},
        )
    }

    @Test fun car() = turn(framed = false) {
        CarScreen(
            catalog = catalog, favorites = setOf("s"), ui = ui, regions = regions, regionId = "ua", onRegion = {}, onPlay = { _, _ -> }, onToggle = {},
            onGoLive = {}, onPrev = {}, onNext = {}, onExit = {}, landscape = landscape, rec = rec, onRec = {}, onRecs = {},
            weather = { WeatherCorner(weather, {}, {}, if (landscape) WeatherSize.FAR else WeatherSize.CAR) },
        )
    }

    private val path = ScreenPath({}, listOf(Crumb.Screen("Настройки") {}))
    @Composable private fun Addressed(screen: @Composable () -> Unit) = CompositionLocalProvider(LocalScreenPath provides path, content = screen)

    private fun globe(prepare: () -> Unit = {}) = turn(framed = false, prepare = prepare) {
        GlobeScreen(
            "it", landscape, mine = regions + Region("la", nameRu = "Лос-Анджелес"), work = CountryWork(emptyMap(), emptyMap(), UiText.Raw("Обновляю") to false, false, {}, { _, _, _, _, _ -> }, { _, _ -> }, {}),
            onStar = { _, _ -> }, onBack = {}, onPick = {},
        )
    }

    @Test fun `the globe`() = globe()

    @Test fun `the globe with the search and the keyboard`() = globe { compose.onNode(hasSetTextAction()).performTextInput("ка"); keyboard(300) }

    @Test fun `the globe with what is done with the stations`() = globe {
        compose.onNodeWithContentDescription("Станции: обновить, добавить свою, импорт").performClick()
        frames(5)
        compose.onNodeWithText("ИМПОРТ ФАЙЛА").assertExists()
    }

    @Test fun `the globe with the question which favourite goes`() = globe {
        compose.onNodeWithContentDescription("Добавить в избранные страны").performClick()
        frames(5)
        compose.onNodeWithText("Какую страну заменить?").assertExists()
    }

    @Composable private fun Stations(guest: String?, screen: @Composable (RegionView) -> Unit) {
        val view = RegionView.of(catalog, listOf("ua", "ru"), "ua", guest)
        CompositionLocalProvider(LocalScreenPath provides rememberCountryPath(catalog, view, if (guest == null) "pop" else null, {}, {}, { _, _ -> })) { screen(view) }
    }

    @Test fun `a genre`() = turn { Stations(null) { GenreScreen(catalog.genres[0], landscape, List(9) { station.copy(id = "$it") }, setOf("1"), "2", {}, { _, _ -> }, {}, {}) } }

    @Test fun `a guest country`() = turn { Stations("fr") { GuestScreen(catalog, "fr", setOf("s"), null, landscape, {}, { _, _ -> }, {}, {}, CountrySyncState(), {}, {}) } }

    private val alarm = Alarm(enabled = true, stationId = "s", stationName = "Хіт ФМ")

    @Test fun `the alarm`() = turn(framed = false) {
        Addressed {
            AlarmScreen(alarm, alarm.copy(id = "again", due = 1), AlarmActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}), stations = { _, _ -> }, troubles = { AlarmTrouble.entries }, volume = { AlarmVolume(1, 15) })
        }
    }

    @Test fun `the alarm that rings`() = turn(framed = false) { AlarmRingScreen(AlarmRing(alarm, "KAZKA - Плакала"), {}, {}, {}) }

    @Test fun `the time of a recording`() = turn { StartTimeOverlay(System.currentTimeMillis(), {}, {}) }

    @Test fun `the old list of countries`() = turn {
        Addressed { CountriesScreen(listOf("ua", "ru"), emptyMap(), emptyMap(), landscape, {}, {}, {}, {}, UiText.Raw("Обновляю") to false, false, { _, _, _, _, _ -> }, { _, _ -> }, {}) }
    }

    @Test fun `the pages of the settings`() = turn {
        Addressed {
            // each in the whole room of the screen
            Box {
                AiServicesScreen(AiConfig(), emptyMap(), { _, _, _, _, _, _ -> null }, {}, { _, _ -> }, {}, {}, {}, {}, {}, showRoutes = true)
                DebugScreen(ScanState(), landscape, {}, {})
                WeatherTestScreen(weather, {}, {}, {})
                CountryRulesScreen(setOf("ua"), listOf("ua"), 0, { _, _ -> }, {})
            }
        }
    }

    @Test fun `home with a photo open`() {
        val file = File(temp.root, "pier.jpg")
        file.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        val open = PhotoView(LoadedPhoto(HeaderPhoto("Pier", "Pier", "u", "p", "Someone", "CC0"), file.path))
        turn(framed = false, prepare = {
            compose.waitUntil(5_000) { frames(1); compose.onAllNodesWithText("Pier").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Someone · CC0").assertExists()
        }) {
            Framed { Home() }
            PhotoViewer(open, emptySet(), {}, {})
        }
    }

    private companion object {
        /** Samsung S24 Ultra and a narrow phone, standing */
        val PHONES = listOf(DpSize(384.dp, 832.dp), DpSize(360.dp, 640.dp))
        /** the panel of the player is about 170 dp high: its lines run out of room one by one */
        val PARTS = listOf(1, 12, 30, 44, 60, 90, 120, 150, 180, 240)
    }
}
