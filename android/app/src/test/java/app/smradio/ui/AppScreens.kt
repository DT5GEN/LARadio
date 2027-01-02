package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import app.smradio.ai.AiConfig
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmRing
import app.smradio.alarm.AlarmTrouble
import app.smradio.alarm.AlarmVolume
import app.smradio.data.Catalog
import app.smradio.data.DEFAULT_GENRES
import app.smradio.data.ProxyConfig
import app.smradio.data.Region
import app.smradio.data.ScanState
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.Song
import app.smradio.playback.dsp.EqState
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.playback.rec.Recording
import app.smradio.schedule.RecPlan
import app.smradio.text.UiText
import app.smradio.weather.City
import app.smradio.weather.TestWeather
import kotlinx.coroutines.flow.MutableStateFlow

/** Every screen of the app with something on it, in the frame it has in [AppRoot]. */
internal class AppScreens {
    var landscape by mutableStateOf(false)
    /** what is over the name of the app on the home screen */
    var header by mutableStateOf(HeaderSkinUi())

    private val stations = DEFAULT_GENRES.map { Station(id = it.id, name = "KIIS", frequency = "102.7 FM", genres = listOf(it.id), region = "ua", streams = listOf(Stream("http://x"))) }
    private val catalog = Catalog(genres = DEFAULT_GENRES, stations = stations)
    private val regions = listOf("ua", "gb", "la").map { Region(it) }
    private val weather = WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, glassOn = false, test = TestWeather(-17.0, 80, false))
    private val ui = PlayerUi(stationId = "s", stationName = "KIIS", track = "KAZKA - Плакала", isPlaying = true)
    private val recs = (1..3).map { Recording("$it", "file:///$it.mp3", "$it.mp3", "Song $it", "Artist $it", "s", "KIIS", listOf("rock"), 1, 10, 200) }
    private val alarm = Alarm(enabled = true, stationId = "s", stationName = "KIIS")
    private val rec = RecState(canRecord = true)

    private val lyrics = LyricsState(Song("KAZKA", "Плакала"), lyrics = Lyrics(lines = listOf(LrcLine(0, "one"), LrcLine(5_000, "two")), plain = null, instrumental = false))

    @Composable private fun Car(text: Boolean) =
        CarScreen(
            catalog = catalog, favorites = setOf("rock"), ui = ui, regions = regions, regionId = "ua", onRegion = {}, onPlay = { _, _ -> }, onToggle = {},
            onGoLive = {}, onPrev = {}, onNext = {}, onExit = {}, landscape = landscape, textOpen = text, lyrics = CarLyrics(lyrics, 0, { 1_000 }, { true }, {}, {}), rec = rec, onRec = {}, onRecs = {},
            weather = { WeatherCorner(weather, {}, {}, if (landscape) WeatherSize.FAR else WeatherSize.CAR) },
        )

    @Composable private fun Recordings(onSchedule: (() -> Unit)?, search: String? = null) =
        RecordingsScreen(
            recs = recs, genres = DEFAULT_GENRES, play = RecPlayState(id = "1", playing = true, posMs = 5_000, durMs = 200_000), showPlayer = landscape,
            landscape = landscape, onBack = {}, onPlay = { _, _ -> }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {}, onSchedule = onSchedule,
            search = search, onSearch = {},
        )

    @Composable private fun LyricsPage(reader: Boolean) = LyricsScreen(
        state = lyrics, offsetMs = 0, position = { 1_000L.takeIf { !reader } }, playing = { !reader }, landscape = landscape, onShift = {}, onSetOffset = {}, onRetry = {},
        onBack = {}, reader = reader,
    )

    /** the shell of the app on its side is a little smaller than the usual size ([LandscapeFrame]) */
    var scale = 1f

    @Composable private fun Framed(content: @Composable () -> Unit) {
        val d = LocalDensity.current
        if (landscape) CompositionLocalProvider(LocalDensity provides Density(d.density * scale, d.fontScale)) { LandscapeShell(
            ui = ui, eqOn = true, rec = rec, onRec = {}, canBack = true, onBack = {}, onToggle = {}, onGoLive = {}, onPrev = {}, onNext = {},
            onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {}, lyricsReady = true, lyricsSynced = true,
            weather = { WeatherCorner(weather, {}, {}, WeatherSize.FAR) }, content = content,
        ) } else PortraitScaffold(
            bottomBar = {
                MiniPlayer(
                    ui = ui, recPlay = RecPlayState(), onRecSeek = {}, onRecStop = {}, onToggle = {}, onGoLive = {}, onPrev = {}, onNext = {}, onOfficial = {},
                    eqOn = true, onEq = {}, rec = rec, onRec = {}, bufferedSec = MutableStateFlow(20), sleepEnd = MutableStateFlow(null), debug = false,
                    onLog = {}, lyricsReady = true, lyricsSynced = true, corner = { WeatherCorner(weather, {}, {}, WeatherSize.SMALL) },
                )
            },
            content = content,
        )
    }

    val screens: Map<String, @Composable () -> Unit> = mapOf(
        "home" to {
            Framed {
                HomeScreen(
                    catalog = catalog, regions = regions, regionId = "ua", onRegion = {}, favorites = setOf("rock"), currentId = "rock", landscape = landscape,
                    onGenre = {}, onSettings = {}, onCar = {}, onRecs = {}, onCountries = {}, onPlay = { _, _ -> }, onFavorite = {}, onOfficial = {}, header = header,
                )
            }
        },
        "genre" to {
            Framed {
                val view = RegionView.of(catalog, regions.map { it.id }, "ua", null)
                CompositionLocalProvider(LocalScreenPath provides rememberCountryPath(catalog, view, "classic-hits", {}, {}, { _, _ -> })) {
                    GenreScreen(DEFAULT_GENRES.first { it.id == "classic-hits" }, landscape, stations, setOf("rock"), "rock", {}, { _, _ -> }, {}, {})
                }
            }
        },
        "guest" to {
            Framed {
                val view = RegionView.of(catalog, regions.map { it.id }, "ua", "fr")
                CompositionLocalProvider(LocalScreenPath provides rememberCountryPath(catalog, view, null, {}, {}, { _, _ -> })) {
                    GuestScreen(catalog, "fr", emptySet(), null, landscape, {}, { _, _ -> }, {}, {}, CountrySyncState(), {}, {})
                }
            }
        },
        "settings" to {
            Framed {
                SettingsScreen(
                    settings = Settings(), sleepEnd = null, onQuality = {}, onBuffer = {}, onSleep = {}, onCrt = {}, onRecMode = {}, scan = ScanState(),
                    onHealthScan = {}, onHideDead = {}, onScanNow = {}, onStopScan = {}, onDebug = {}, onOpenLog = {}, onShareLog = {}, onCountries = {},
                    onAdmin = {}, onBack = {}, weather = { WeatherSettings(weather, {}, {}, {}, {}, onGlass = {}) }, looks = { LookSettings(InterfaceLook()) }, copy = { CopySettings(CopyButtons({}, {}, {})) },
                )
            }
        },
        "alarm" to {
            AlarmScreen(alarm, alarm.copy(id = "again", due = 1), AlarmActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}), stations = { _, _ -> }, troubles = { AlarmTrouble.entries }, volume = { AlarmVolume(1, 15) })
        },
        "ringing" to { AlarmRingScreen(AlarmRing(alarm, "KAZKA - Плакала"), {}, {}, {}) },
        "globe" to {
            GlobeScreen(
                "it", landscape, mine = regions, work = CountryWork(emptyMap(), emptyMap(), null, false, {}, { _, _, _, _, _ -> }, { _, _ -> }, {}),
                onStar = { _, _ -> }, onBack = {}, onPick = {},
            )
        },
        "car" to {
            Car(text = false)
        },
        "equaliser" to { Framed { EqScreen(state = EqState(enabled = true), onChange = { _, _ -> }, onBack = {}, onCompare = {}) } },
        "forecast" to { Framed { ForecastScreen(weather, onBack = {}) } },
        "recordings" to {
            Framed {
                Recordings(onSchedule = {})
            }
        },
        "schedule" to {
            Framed {
                ScheduleScreen(
                    plans = listOf(RecPlan("p", "s", "KIIS", startMs = System.currentTimeMillis() + 3_600_000, durationMin = 60)), catalog = catalog,
                    tabs = regions, playingRegion = "ua", favorites = emptySet(), landscape = landscape, onBack = {}, onAdd = {}, onDelete = {}, onToggle = {},
                    onUpdate = {},
                )
            }
        },
        "start of a recording" to { Framed { StartTimeOverlay(System.currentTimeMillis(), {}, {}) } },
        "old countries" to { Framed { CountriesScreen(listOf("ua", "la"), emptyMap(), emptyMap(), landscape, {}, {}, {}, {}, null, false, { _, _, _, _, _ -> }, { _, _ -> }, {}) } },
        "ai" to { Framed { AiServicesScreen(AiConfig(), emptyMap(), { _, _, _, _, _, _ -> null }, {}, { _, _ -> }, {}, {}, {}, {}, {}, showRoutes = true) } },
        "log" to { Framed { DebugScreen(ScanState(), landscape, {}, {}) } },
        "weather test" to { Framed { WeatherTestScreen(weather, {}, {}, {}) } },
        "rules" to { Framed { CountryRulesScreen(setOf("ua"), listOf("ua"), 0, { _, _ -> }, {}) } },
        "saved lyrics" to { Framed { SavedLyricsScreen(emptyList(), LyricsSearchState(), landscape, {}, {}, {}, { false }, { _, _ -> }, { _, _ -> }, {}) } },
        "lyrics" to { Framed { LyricsPage(reader = false) } },
        "reader" to { Framed { LyricsPage(reader = true) } },
        "network" to { Framed { ProxyScreen(ProxyConfig(), emptyMap(), {}, { _, _ -> UiText.Raw("") }, {}, {}, {}, 0, {}, 0, {}, onBack = {}) } },
        "car text" to { Car(text = true) },
        "car recordings" to { Recordings(onSchedule = null) },
        "car forecast" to { ForecastScreen(weather, onBack = {}) },
        "search of the recordings" to { Framed { Recordings(onSchedule = {}, search = "song") } },
    )
}
