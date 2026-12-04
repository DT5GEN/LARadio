package app.smradio.ui

import androidx.core.net.toUri
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.smradio.data.Genre
import app.smradio.data.regionOf
import app.smradio.lyrics.RecordingMatch
import app.smradio.lyrics.Song
import app.smradio.lyrics.TrackName
import app.smradio.playback.rec.Recording
import app.smradio.text.UiText
import app.smradio.text.asString
import app.smradio.ui.nav.NavViewModel
import app.smradio.ui.nav.Destination
import kotlinx.coroutines.delay
import app.smradio.BackgroundPolicy

@Composable
fun AppRoot(
    vm: PlayerViewModel,
    settingsVm: SettingsViewModel,
    routingVm: RoutingViewModel,
    recordingsVm: RecordingsViewModel,
    countriesVm: CountriesViewModel,
    lyricsVm: LyricsViewModel,
    savedLyricsVm: SavedLyricsViewModel,
    translationVm: TranslationViewModel,
    listenVm: ListenViewModel,
    notesVm: SongNotesViewModel,
    aiVm: AiServicesViewModel,
    weatherVm: WeatherViewModel,
    /** the back stack: kept in a ViewModel so a rotation does not lose the open screen (D-125) */
    navVm: NavViewModel,
    /** is the app on screen (lookups ahead stop in the background, [BackgroundPolicy]) */
    isVisible: () -> Boolean = { true },
    /** the segment display style (hidden menu, experimental) */
    segments: SegmentStyle = SegmentStyle.OFF,
    onSegments: (SegmentStyle) -> Unit = {},
    /** brighter on the charger (hidden menu, experimental) */
    boost: Boolean = false,
    onBoost: (Boolean) -> Unit = {},
    /** the colour of the whole interface (hidden menu, experimental) */
    palette: UiPalette = UiPalette.GREEN,
    onPalette: (UiPalette) -> Unit = {},
    /** what the radio does when another app plays sound (hidden menu, experimental) */
    otherAudio: app.smradio.playback.OtherAudio.Mode = app.smradio.playback.OtherAudio.Mode.DUCK,
    onOtherAudio: (app.smradio.playback.OtherAudio.Mode) -> Unit = {},
) {
    val catalog by vm.catalog.collectAsState()
    val favorites by vm.favorites.collectAsState(initial = emptySet())
    val savedRegion by vm.region.collectAsState(initial = "la")
    val ui by vm.ui.collectAsState()
    val eq by vm.eq.collectAsState()
    val rec by vm.rec.collectAsState()
    val nav by navVm.stack.collectAsState()
    val open: (Destination) -> Unit = navVm::open
    val back: () -> Unit = navVm::back
    val proxyConfig by routingVm.config.collectAsState()
    val proxyTests by routingVm.tests.collectAsState()
    val scan by vm.scan.collectAsState()
    val selectedIds by vm.selectedRegions.collectAsState(initial = listOf("la", "es", "se"))
    val syncInfo by countriesVm.syncInfo.collectAsState()
    val syncState by countriesVm.syncState.collectAsState()
    val userMsg by countriesVm.userMsg.collectAsState()
    val userBusy by countriesVm.userBusy.collectAsState()
    val plans by recordingsVm.plans.collectAsState()
    val recordings by recordingsVm.recordings.collectAsState()
    val recPlay by vm.recPlay.collectAsState()
    val recShuffle by vm.recShuffle.collectAsState()
    val runningShows by recordingsVm.running.collectAsState()
    // while a saved song plays, the bottom controls belong to it, not to the radio
    val playingRec = recPlay.id?.let { id -> recordings.find { it.id == id } }
    // lyrics are looked up ahead for every new song, so the "lyrics" tab appears only when there is a text
    // (one small request per song, cached; not in the car)
    val lyricsState by lyricsVm.state.collectAsState()
    val savedLyrics by savedLyricsVm.saved.collectAsState()
    val translation by translationVm.state.collectAsState()
    val listenOffsets by listenVm.offsets.collectAsState()
    val noteState by notesVm.state.collectAsState()
    val aiConfig by aiVm.config.collectAsState()
    val aiTests by aiVm.tests.collectAsState()
    val weather by weatherVm.state.collectAsState()
    // the buttons "the meaning" / "the analysis" exist only with at least one AI service connected
    val notes = noteState.takeIf { aiConfig.profiles.isNotEmpty() }
    val explain: (app.smradio.ai.SongPrompts.Kind, Song?, app.smradio.lyrics.Lyrics?) -> Unit = { kind, song, l ->
        if (song != null) notesVm.request(kind, song, l?.let { x -> x.lines.joinToString("\n") { it.text }.ifBlank { x.plain.orEmpty() } }, translation.language)
    }
    val lyricsOffset by lyricsVm.offsetMs.collectAsState()
    val songNow: () -> Song? = {
        val saved = playingRec
        if (saved != null) TrackName.of(saved.artist, saved.title, saved.durationSec.takeIf { !saved.partial }) else vm.radioSong().first
    }
    val songPosition: () -> Long? = {
        val saved = playingRec
        if (saved != null) vm.recPlay.value.posMs.toLong().takeIf { !saved.partial } else vm.radioSong().second
    }
    val songPlaying: () -> Boolean = { if (playingRec != null) vm.recPlay.value.playing else vm.ui.value.isPlaying }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(playingRec?.id, nav.inCar) {
        if (nav.inCar) return@LaunchedEffect
        while (true) {
            onScreen.awaitOnScreen()
            if (BackgroundPolicy.lyricsAhead(isVisible(), nav.inCar)) lyricsVm.loadAhead(songNow())
            delay(1_000)
        }
    }
    val lyricsReady = lyricsState.lyrics?.let { !it.instrumental && (it.lines.isNotEmpty() || !it.plain.isNullOrBlank()) } == true
    val lyricsSynced = lyricsState.lyrics?.lines?.isNotEmpty() == true
    val recMode = playingRec != null
    val shownUi = if (playingRec != null) ui.copy(
        stationId = ui.stationId ?: "rec",
        stationName = T.REC_SOURCE + playingRec.stationName.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(),
        track = recPlay.error?.asString() ?: ((playingRec.artist?.let { "$it — " } ?: "") + playingRec.title),
        isPlaying = recPlay.playing, buffering = false, failed = false, reconnecting = false, offline = false,
        info = UiText.Raw(T.REC_INFO), behindSec = 0, fromRecording = true,
    ) else ui
    val deleteRecording: (Recording) -> Unit = { vm.leaveIfPlaying(it); recordingsVm.delete(it) }
    val doToggle: () -> Unit = if (recMode) vm::toggleRecPlay else vm::togglePlay
    val doGoLive: (() -> Unit)? = if (recMode) null else vm::goLive
    val doPrev: () -> Unit = if (recMode) vm::previousRec else vm::previous
    val doNext: () -> Unit = if (recMode) vm::nextRec else vm::next
    val appContext = LocalContext.current
    var crash by remember { mutableStateOf(app.smradio.debug.CrashReports.pending(appContext)) }
    crash?.let { report ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            containerColor = Panel,
            title = { Text(T.CRASH_TITLE, color = TextMain) },
            text = {
                Text(
                    report.lineSequence().firstOrNull().orEmpty() + "\n\n" + T.CRASH_TEXT,
                    color = Muted,
                )
            },
            confirmButton = {
                Text(
                    T.SEND_REPORT, color = Lit, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { try { app.smradio.debug.CrashReports.share(appContext, report) } catch (_: Throwable) { } }.padding(12.dp),
                )
            },
            dismissButton = {
                Text(
                    T.CLOSE, color = Sand, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { app.smradio.debug.CrashReports.dismiss(appContext); crash = null }.padding(12.dp),
                )
            },
        )
    }
    val settings by settingsVm.settings.collectAsState()
    val sleepEnd by settingsVm.sleepEnd.collectAsState()
    val context = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // read during composition (not inside the lambda): the effect level follows the setting at the moment of the tap
    val crtLevel = settings.crt
    androidx.compose.runtime.SideEffect { CrtFx.level = crtLevel }

    // one tab per region; everything below works on the selected region only
    // the tabs are the countries the user ticked (max 3), in the order he picked them
    val regions = selectedIds.mapNotNull { id -> catalog.regions.find { it.id == id } ?: regionOf(id) }
        .ifEmpty { catalog.regions.take(1) }
    val regionId = regions.find { it.id == savedRegion }?.id ?: regions.firstOrNull()?.id ?: "la"
    val regionStations = catalog.stations.filter { it.region == regionId }
    val regionCatalog = catalog.copy(
        stations = regionStations,
        genres = catalog.genres.filter { g -> regionStations.any { g.id in it.genres } },
    )
    val onRegion: (String) -> Unit = { id -> if (id != regionId) { navVm.withoutGenres(); vm.setRegion(id) } }

    // the car screen handles back itself (its own genre list, then exit)
    BackHandler(enabled = nav.canGoBack && nav.top != Destination.Car) {
        if (nav.top == Destination.Settings) app.smradio.debug.DebugLog.i("UI", "назад: жест или кнопка системы (настройки)")
        back()
    }

    // the weather in the corner (portrait panel, landscape status line, car screen): tap — wipe the glass, hold — forecast
    val showWeather = (weather.enabled || weather.test != null) && weather.shown != null
    val weatherCorner: (@Composable () -> Unit)? =
        if (showWeather) ({ WeatherCorner(weather, onOpen = { open(Destination.Forecast) }, onWipe = weatherVm::toggleWiping) }) else null
    val carWeather: (@Composable () -> Unit)? =
        if (showWeather) ({ WeatherCorner(weather, onOpen = { open(Destination.Forecast) }, onWipe = weatherVm::toggleWiping, big = true) }) else null

    if (nav.inCar && nav.top == Destination.Forecast) {
        ForecastScreen(weather, onBack = back)
        return
    }
    if (nav.top == Destination.CarRecordings) {
        RecordingsScreen(
            recs = recordings, genres = catalog.genres, play = recPlay, landscape = landscape,
            onBack = back,
            onPlay = vm::playRecording, onToggle = vm::toggleRecPlay, onPrev = vm::previousRec, onNext = vm::nextRec,
            onSeek = vm::seekRec, onDelete = deleteRecording, onSchedule = null,
            shuffle = recShuffle, onShuffle = vm::setRecShuffle,
        )
        return
    }
    if (nav.inCar) {
        CarScreen(
            catalog = regionCatalog, favorites = favorites, ui = ui,
            regions = regions, regionId = regionId, onRegion = onRegion,
            onPlay = { station, list -> vm.play(station, list) },
            onToggle = vm::togglePlay, onGoLive = vm::goLive, onPrev = vm::previous, onNext = vm::next,
            onExit = back,
            landscape = landscape,
            rec = rec, onRec = vm::toggleRecord, onRecs = { open(Destination.CarRecordings) },
            weather = carWeather,
        )
        return
    }

    fun openOfficial(stationId: String?) {
        val url = catalog.stations.find { it.id == stationId }?.officialPlayer ?: return
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    val body: @Composable () -> Unit = { Box(Modifier.fillMaxSize()) {
        val genre = regionCatalog.genres.find { it.id == nav.genre }
        // the lyrics page slides over the screen it was opened from
        val under = if (nav.top == Destination.Lyrics) nav.back().top else nav.top
        when (under) {
            Destination.Countries -> {
                CountriesScreen(
                    selected = selectedIds,
                    info = syncInfo,
                    state = syncState,
                    landscape = landscape,
                    onBack = back,
                    onToggle = countriesVm::toggleCountry,
                    onSync = countriesVm::syncCountry,
                    onSyncAll = countriesVm::syncAllCountries,
                    userMsg = userMsg,
                    userBusy = userBusy,
                    onAddStation = countriesVm::addManualStation,
                    onImport = countriesVm::importStationsFile,
                    onClearMsg = countriesVm::clearUserMsg,
                )
            }
            Destination.Schedule -> {
                ScheduleScreen(
                    plans = plans,
                    catalog = catalog,
                    tabs = regions,
                    playingRegion = catalog.stations.find { it.id == ui.stationId }?.region,
                    favorites = favorites,
                    landscape = landscape,
                    onBack = back,
                    onAdd = recordingsVm::addPlan,
                    onDelete = recordingsVm::deletePlan,
                    onToggle = recordingsVm::togglePlan,
                    onUpdate = recordingsVm::updatePlan,
                    running = runningShows,
                    onStopRunning = { app.smradio.schedule.ScheduledRecordingService.stopAll(context) },
                )
            }
            Destination.Recordings -> {
                RecordingsScreen(
                    showPlayer = false,
                    recs = recordings,
                    genres = catalog.genres,
                    play = recPlay,
                    landscape = landscape,
                    onBack = back,
                    onPlay = vm::playRecording,
                    onToggle = vm::toggleRecPlay,
                    onPrev = vm::previousRec,
                    onNext = vm::nextRec,
                    onSeek = vm::seekRec,
                    onDelete = deleteRecording,
                    onSchedule = { open(Destination.Schedule) },
                    onLyrics = { open(Destination.SavedLyrics) },
                    shuffle = recShuffle,
                    onShuffle = vm::setRecShuffle,
                )
            }
            Destination.SavedLyrics -> {
                val results by savedLyricsVm.results.collectAsState()
                SavedLyricsScreen(
                    saved = savedLyrics,
                    results = results,
                    landscape = landscape,
                    onSearch = savedLyricsVm::search,
                    onOpenSaved = { savedLyricsVm.open(it); open(Destination.LyricsReader) },
                    onOpenHit = { savedLyricsVm.open(it); open(Destination.LyricsReader) },
                    isSaved = { savedLyricsVm.isSaved(it, savedLyrics) },
                    onToggleSave = savedLyricsVm::toggleSave,
                    onBack = back,
                )
            }
            Destination.LyricsReader -> {
                val opened by savedLyricsVm.opened.collectAsState()
                val o = opened
                if (o == null) {
                    // after process death the opened text is gone: back to the list
                    LaunchedEffect(Unit) { back() }
                } else {
                    // a saved recording of this song: a tap on a paragraph plays it from there
                    val rec = remember(o.song, recordings) { RecordingMatch.find(o.song, recordings) }
                    LyricsScreen(
                        state = LyricsState(song = o.song, lyrics = o.lyrics),
                        offsetMs = rec?.let { listenOffsets[it.id] } ?: 0,
                        position = { rec?.let { r -> vm.recPlay.value.takeIf { it.id == r.id }?.posMs?.toLong() } },
                        playing = { rec != null && vm.recPlay.value.let { it.id == rec.id && it.playing } },
                        landscape = landscape,
                        onShift = { d -> rec?.let { listenVm.shift(it.id, d) } },
                        onSetOffset = { v -> rec?.let { listenVm.set(it.id, v) } },
                        onRetry = {},
                        onBack = back,
                        reader = true,
                        listenFrom = rec?.let { recordingLabel(it) },
                        listenDurationMs = rec?.durationSec?.takeIf { it > 0 }?.let { it * 1000L },
                        onPlayClip = { range -> rec?.let { vm.playClip(it.id, range.startMs, range.endMs) } },
                        notes = notes,
                        onNote = { k -> explain(k, o.song, o.lyrics) },
                        onNoteAgain = notesVm::again,
                        onNoteClose = notesVm::close,
                        onNotesSeen = { notesVm.check(o.song, translation.language) },
                        saved = savedLyricsVm.isSaved(o.song, savedLyrics),
                        onToggleSave = { savedLyricsVm.toggleSave(o.song, o.lyrics) },
                        translation = translation,
                        onBindParagraphs = translationVm::bind,
                        onToggleParagraph = translationVm::toggle,
                        onTranslateAll = translationVm::toggleAll,
                        onLanguage = translationVm::setLanguage,
                        aiTranslate = aiConfig.profiles.isNotEmpty(),
                        onEngine = translationVm::setEngine,
                        onHintShown = translationVm::hintShown,
                    )
                }
            }
            Destination.Log -> {
                DebugScreen(scan = scan, landscape = landscape, onBack = back, onShare = vm::shareLog)
            }
            Destination.Forecast -> ForecastScreen(weather, onBack = back)
            Destination.WeatherTest -> WeatherTestScreen(weather, onSet = weatherVm::setTest, onStyle = weatherVm::setFrostStyle, onBack = back)
            Destination.AiServices -> {
                AiServicesScreen(
                    config = aiConfig, tests = aiTests,
                    onAdd = aiVm::add, onRemove = aiVm::remove, onMove = aiVm::move, onTest = aiVm::test, onRoute = aiVm::cycleRoute, onRouteAll = aiVm::setRouteAll, onAutoOpen = aiVm::setAutoOpen,
                    onBack = back,
                )
            }
            Destination.CountryRules -> {
                CountryRulesScreen(
                    locked = proxyConfig.lockedRegions.toSet(), tabs = selectedIds, profilesCount = proxyConfig.profiles.size,
                    onToggle = routingVm::setCountryLock, onBack = back,
                )
            }
            Destination.Proxy -> {
                ProxyScreen(
                    config = proxyConfig, tests = proxyTests,
                    onMode = routingVm::setMode, onImport = routingVm::importLinks, onRemove = routingVm::remove, onTest = routingVm::test,
                    onTestAll = routingVm::testAll,
                    lockedCount = proxyConfig.lockedRegions.size,
                    onRules = { open(Destination.CountryRules) },
                    aiCount = aiConfig.profiles.size,
                    onAi = { open(Destination.AiServices) },
                    onWeatherTest = { open(Destination.WeatherTest) },
                    segments = segments,
                    onSegments = onSegments,
                    boost = boost,
                    onBoost = onBoost,
                    palette = palette,
                    onPalette = onPalette,
                    otherAudio = otherAudio,
                    onOtherAudio = onOtherAudio,
                    onBack = back,
                )
            }
            Destination.Settings -> {
                SettingsScreen(
                    settings = settings,
                    sleepEnd = sleepEnd,
                    onQuality = settingsVm::setQuality,
                    onBuffer = settingsVm::setBuffer,
                    onSleep = settingsVm::setSleepTimer,
                    onCrt = settingsVm::setCrt,
                    onRecMode = settingsVm::setRecMode,
                    scan = scan,
                    onHealthScan = vm::setHealthScan,
                    onHideDead = vm::setHideDead,
                    onScanNow = vm::scanNow,
                    onStopScan = vm::stopScan,
                    onDebug = settingsVm::setDebug,
                    onOpenLog = { open(Destination.Log) },
                    onShareLog = vm::shareLog,
                    onCountries = { open(Destination.Countries) },
                    onAdmin = { open(Destination.Proxy) },
                    onBack = back,
                    weather = {
                        WeatherSettings(weather, weatherVm::setEnabled, weatherVm::search, weatherVm::pickCity, weatherVm::stepInterval, weatherVm::setGlass)
                    },
                )
            }
            Destination.Eq -> {
                EqScreen(state = eq, onChange = vm::setEq, onBack = back)
            }
            else -> if (genre == null) {
                HomeScreen(
                    catalog = regionCatalog,
                    regions = regions,
                    regionId = regionId,
                    onRegion = onRegion,
                    favorites = favorites,
                    currentId = ui.stationId,
                    landscape = landscape,
                    onGenre = { open(Destination.Genre(it.id)) },
                    onSettings = { open(Destination.Settings) },
                    onCar = { open(Destination.Car) },
                    onRecs = { open(Destination.Recordings) },
                    onCountries = { open(Destination.Countries) },
                    onPlay = { station, list -> vm.play(station, list) },
                    onFavorite = vm::toggleFavorite,
                    onOfficial = ::openOfficial,
                )
            } else {
                GenreScreen(
                    genre = genre,
                    landscape = landscape,
                    stations = regionStations.filter { genre.id in it.genres },
                    favorites = favorites,
                    currentId = ui.stationId,
                    onBack = back,
                    onPlay = { station, list -> vm.play(station, list) },
                    onFavorite = vm::toggleFavorite,
                    onOfficial = ::openOfficial,
                )
            }
        }
        AnimatedVisibility(
            visible = nav.top == Destination.Lyrics,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            // a saved recording plays: the same page as from "saved lyrics" — "▶ СЛУШАТЬ" plays its paragraphs, and the
            // offset is the recording's own (kept), not the radio song's
            val playingNow = playingRec
            LyricsScreen(
                state = lyricsState,
                offsetMs = playingNow?.let { listenOffsets[it.id] ?: 0L } ?: lyricsOffset,
                position = songPosition,
                playing = songPlaying,
                landscape = landscape,
                onShift = { d -> if (playingNow != null) listenVm.shift(playingNow.id, d) else lyricsVm.shift(d) },
                onSetOffset = { v -> if (playingNow != null) listenVm.set(playingNow.id, v) else lyricsVm.setOffset(v) },
                onRetry = { lyricsVm.load(songNow()) },
                onBack = back,
                listenFrom = playingNow?.let { recordingLabel(it) },
                listenDurationMs = playingNow?.durationSec?.takeIf { it > 0 }?.let { it * 1000L },
                onPlayClip = { range -> playingNow?.let { vm.playClip(it.id, range.startMs, range.endMs) } },
                saved = lyricsState.song?.takeIf { lyricsReady }?.let { savedLyricsVm.isSaved(it, savedLyrics) },
                onToggleSave = {
                    val s = lyricsState.song
                    val l = lyricsState.lyrics
                    if (s != null && l != null) savedLyricsVm.toggleSave(s, l)
                },
                translation = translation,
                onBindParagraphs = translationVm::bind,
                onToggleParagraph = translationVm::toggle,
                onTranslateAll = translationVm::toggleAll,
                onLanguage = translationVm::setLanguage,
                aiTranslate = aiConfig.profiles.isNotEmpty(),
                onEngine = translationVm::setEngine,
                onHintShown = translationVm::hintShown,
                notes = notes,
                onNote = { k -> explain(k, lyricsState.song, lyricsState.lyrics) },
                onNoteAgain = notesVm::again,
                onNoteClose = notesVm::close,
                onNotesSeen = { lyricsState.song?.let { notesVm.check(it, translation.language) } },
            )
        }
    } }

    if (landscape) {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density * 0.85f, d.fontScale)) {
            LandscapeShell(
                ui = shownUi,
                eqOn = eq.enabled,
                rec = rec,
                onRec = vm::toggleRecord,
                canBack = nav.canGoBack,
                onBack = back,
                onToggle = doToggle,
                onGoLive = doGoLive,
                onPrev = doPrev,
                onNext = doNext,
                onEq = { open(Destination.Eq) },
                onSettings = { open(Destination.Settings) },
                onCar = { open(Destination.Car) },
                onRecs = { open(Destination.Recordings) },
                onOfficial = { openOfficial(ui.stationId) },
                onLyrics = { lyricsVm.load(songNow()); open(Destination.Lyrics) },
                lyricsReady = lyricsReady,
                lyricsSynced = lyricsSynced,
                weather = weatherCorner,
                content = body,
            )
        }
    } else {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                MiniPlayer(
                    ui = shownUi,
                    recPlay = recPlay,
                    onRecSeek = vm::seekRec,
                    onRecStop = vm::stopRec,
                    onToggle = doToggle,
                    onGoLive = doGoLive,
                    onPrev = doPrev,
                    onNext = doNext,
                    onOfficial = { openOfficial(ui.stationId) },
                    eqOn = eq.enabled,
                    onEq = { open(Destination.Eq) },
                    rec = rec,
                    onRec = vm::toggleRecord,
                    bufferedSec = vm.bufferedSec,
                    sleepEnd = settingsVm.sleepEnd,
                    debug = settings.debug,
                    onLog = { open(Destination.Log) },
                    onCancelArm = vm::cancelArm,
                    onStopBackground = vm::stopBackground,
                    // "TXT" in the info row instead of a tab over the screen (it covered the lyrics and other screens)
                    lyricsReady = lyricsReady,
                    lyricsSynced = lyricsSynced,
                    onLyrics = { lyricsVm.load(songNow()); open(Destination.Lyrics) },
                    corner = weatherCorner,
                    scheduled = runningShows.firstOrNull()?.let { s ->
                        androidx.compose.ui.res.stringResource(app.smradio.R.string.rec_scheduled_running, s.stationName, java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(s.endMs)))
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) { body() }
        }
    }
}

/** "POWER 106 · 01.12": which recording the paragraphs of the lyrics play from. */
private fun recordingLabel(r: Recording): String {
    val date = java.text.SimpleDateFormat("dd.MM", java.util.Locale.getDefault()).format(java.util.Date(r.timeMs))
    return listOf(r.stationName, date).filter { it.isNotBlank() }.joinToString(" · ")
}
