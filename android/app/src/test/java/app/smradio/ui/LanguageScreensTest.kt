package app.smradio.ui

import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.smradio.alarm.AlarmVolume
import app.smradio.alarm.AlarmTrouble
import app.smradio.ai.AiConfig
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmRing
import app.smradio.data.COUNTRIES
import app.smradio.data.Catalog
import app.smradio.data.DEFAULT_GENRES
import app.smradio.data.Region
import app.smradio.data.ScanState
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.playback.dsp.EqState
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.playback.rec.Recording
import app.smradio.schedule.RecPlan
import app.smradio.text.Language
import app.smradio.text.speaking
import app.smradio.weather.City
import app.smradio.weather.TestWeather
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every screen opens in every language, and nothing that has room in Russian is cut in another one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w900dp-h900dp")
class LanguageScreensTest {
    @get:Rule val compose = createComposeRule()

    private val stations = DEFAULT_GENRES.map { Station(id = it.id, name = "KIIS", frequency = "102.7 FM", genres = listOf(it.id), region = "ua", streams = listOf(Stream("http://x"))) }
    private val catalog = Catalog(genres = DEFAULT_GENRES, stations = stations)
    private val regions = listOf("ua", "gb", "la").map { Region(it) }
    private val weather = WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, glassOn = false, test = TestWeather(-17.0, 80, false))
    private val ui = PlayerUi(stationId = "s", stationName = "KIIS", track = "KAZKA - Плакала", isPlaying = true)
    private val recs = (1..3).map { Recording("$it", "file:///$it.mp3", "$it.mp3", "Song $it", "Artist $it", "s", "KIIS", listOf("rock"), 1, 10, 200) }
    private val alarm = Alarm(enabled = true, stationId = "s", stationName = "KIIS")
    private val rec = RecState(canRecord = true)

    private var language by mutableStateOf(Language.RU)
    private var landscape by mutableStateOf(false)
    private var screen by mutableStateOf(0)

    @Composable private fun Framed(content: @Composable () -> Unit) {
        if (landscape) LandscapeShell(
            ui = ui, eqOn = true, rec = rec, onRec = {}, canBack = true, onBack = {}, onToggle = {}, onGoLive = {}, onPrev = {}, onNext = {},
            onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {}, lyricsReady = true, lyricsSynced = true,
            weather = { WeatherCorner(weather, {}, {}, WeatherSize.FAR) }, content = content,
        ) else PortraitScaffold(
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

    private val screens: Map<String, @Composable () -> Unit> = mapOf(
        "home" to {
            Framed {
                HomeScreen(
                    catalog = catalog, regions = regions, regionId = "ua", onRegion = {}, favorites = setOf("rock"), currentId = "rock", landscape = landscape,
                    onGenre = {}, onSettings = {}, onCar = {}, onRecs = {}, onCountries = {}, onPlay = { _, _ -> }, onFavorite = {}, onOfficial = {},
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
                    onAdmin = {}, onBack = {}, weather = { WeatherSettings(weather, {}, {}, {}, {}, onGlass = {}) }, looks = { LookSettings(InterfaceLook()) },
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
            CarScreen(
                catalog = catalog, favorites = setOf("rock"), ui = ui, regions = regions, regionId = "ua", onRegion = {}, onPlay = { _, _ -> }, onToggle = {},
                onGoLive = {}, onPrev = {}, onNext = {}, onExit = {}, landscape = landscape, rec = rec, onRec = {}, onRecs = {},
                weather = { WeatherCorner(weather, {}, {}, if (landscape) WeatherSize.FAR else WeatherSize.CAR) },
            )
        },
        "equaliser" to { Framed { EqScreen(state = EqState(enabled = true), onChange = { _, _ -> }, onBack = {}, onCompare = {}) } },
        "forecast" to { Framed { ForecastScreen(weather, onBack = {}) } },
        "recordings" to {
            Framed {
                RecordingsScreen(
                    recs = recs, genres = DEFAULT_GENRES, play = RecPlayState(id = "1", playing = true, posMs = 5_000, durMs = 200_000), showPlayer = landscape,
                    landscape = landscape, onBack = {}, onPlay = { _, _ -> }, onToggle = {}, onPrev = {}, onNext = {}, onSeek = {}, onDelete = {}, onSchedule = {},
                    search = null, onSearch = {},
                )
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
    )

    @Test fun `every screen opens and holds its labels upright`() = all(lying = false)
    @Test fun `every screen opens and holds its labels lying`() = all(lying = true)

    private fun all(lying: Boolean) {
        landscape = lying
        compose.mainClock.autoAdvance = false
        val bodies = screens.values.toList()
        compose.setContent {
            val base = LocalContext.current
            // still the activity, with other texts
            val spoken = base.speaking(language)
            val context = remember(language) { object : ContextWrapper(base) { override fun getResources() = spoken.resources } }
            val config = Configuration(context.resources.configuration).apply { orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT }
            CompositionLocalProvider(LocalContext provides context, LocalResources provides context.resources, LocalConfiguration provides config, LocalPhoneState provides PhoneState(87)) {
                Box(Modifier.requiredSize(if (landscape) DpSize(832.dp, 384.dp) else DpSize(384.dp, 832.dp))) {
                    key(screen, language) { WithClock(shown = clockShown(landscape), brand = !landscape) { bodies[screen]() } }
                }
            }
        }
        val cut = ArrayList<String>()
        for ((i, name) in screens.keys.withIndex()) {
            screen = i
            language = Language.RU
            val russian = labels()
            assertTrue(name, russian.isNotEmpty())
            for (l in Language.entries - Language.RU) {
                language = l
                val here = labels()
                for ((n, label) in here.withIndex()) {
                    // the lists are in the order of their own alphabet, so a label is held against the one in its place only roughly
                    val was = russian.getOrNull(n)?.trouble
                    if (label.trouble != null && was == null) cut += "$name ${l.tag}: ${label.trouble} «${label.text}» (${russian.getOrNull(n)?.text})"
                }
            }
        }
        assertEquals("", cut.joinToString("\n"))
    }

    private class Label(val text: String, val trouble: String?)

    private fun labels(): List<Label> {
        repeat(3) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        return compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull(::label)
    }

    private fun label(node: SemanticsNode): Label? {
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: return null
        val out = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        val laid = out.firstOrNull() ?: return null
        val broken = (0 until laid.lineCount - 1).any { line ->
            val end = laid.getLineEnd(line)
            end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()
        }
        val caps = text.any { it.isLetter() } && text == text.uppercase()
        // what stands before it in the row has pushed it over the edge; a row that scrolls is meant to go on there
        val scrolls = generateSequence(node.parent) { it.parent }.any { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
        return Label(
            text,
            when {
                !scrolls && node.boundsInRoot.height > 0 && node.boundsInRoot.width < node.size.width - 1 -> "pushed out"
                laid.didOverflowHeight || (0 until laid.lineCount).any { laid.isLineEllipsized(it) || laid.getLineRight(it) > laid.size.width + 1 } -> "cut"
                broken -> "a word is broken"
                caps && text.length < 24 && laid.lineCount > 1 + text.count { it == '\n' } -> "in ${laid.lineCount} lines"
                else -> null
            },
        )
    }

    @Test fun `the fonts of the app have every letter of every language`() {
        val letters = "АаӘәБбВвГгҒғДдЕеЁёЖжЗзИиЙйКкҚқЛлМмНнҢңОоӨөПпРрСсТтУуҰұҮүФфХхҺһЦцЧчШшЩщЪъЫыІіЬьЭэЮюЯяЄєЇїҐґÁáÉéÍíÓóÚúÜüÑñ¿¡ÀàÂâÃãÇçÊêÔôÕõ"
        for (face in listOf(Typeface.MONOSPACE, Typeface.DEFAULT, Typeface.DEFAULT_BOLD)) {
            val paint = Paint().apply { typeface = face }
            assertEquals("", letters.filter { !paint.hasGlyph("$it") })
        }
    }

    @Test fun `every country has a name in every language`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        for (l in Language.entries) {
            val names = AllCountries.of(app.speaking(l)).entries
            assertEquals(l.tag, COUNTRIES.size + 1, names.map { it.name }.distinct().size)
            assertTrue(l.tag, names.none { it.name.isBlank() || it.name == it.id.uppercase() })
        }
    }
}
