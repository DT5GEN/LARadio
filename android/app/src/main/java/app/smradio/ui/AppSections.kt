package app.smradio.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.smradio.R
import app.smradio.alarm.AlarmService
import app.smradio.alarm.AlarmTrouble
import app.smradio.alarm.PhoneVolume
import app.smradio.data.Catalog
import app.smradio.debug.DebugLog
import app.smradio.lyrics.RecordingMatch
import app.smradio.lyrics.Song
import app.smradio.playback.OtherAudio
import app.smradio.skins.AppIcon
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import app.smradio.schedule.ScheduledRecordingService
import app.smradio.skins.HeaderSkin
import app.smradio.skins.LoadedPhoto
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import app.smradio.ui.nav.NavViewModel

/** The view models of the main screen, handed to its parts together. */
internal class AppModels(
    val player: PlayerViewModel,
    val settings: SettingsViewModel,
    val routing: RoutingViewModel,
    val recordings: RecordingsViewModel,
    val countries: CountriesViewModel,
    val lyrics: LyricsViewModel,
    val savedLyrics: SavedLyricsViewModel,
    val translation: TranslationViewModel,
    val listen: ListenViewModel,
    val notes: SongNotesViewModel,
    val ai: AiServicesViewModel,
    val weather: WeatherViewModel,
    val nav: NavViewModel,
    val diag: DiagnosticsViewModel,
    val alarm: AlarmViewModel,
)

/** What the section screens share: the back stack, the orientation, the chosen country, the station, the recordings. */
internal class RootState(
    val m: AppModels,
    val nav: BackStack,
    val landscape: Boolean,
    /** the whole catalog; [region] has the chosen country's part */
    val catalog: Catalog,
    val region: RegionView,
    val onRegion: (String) -> Unit,
    /** a country chosen in the address line, one of the three or a guest */
    val onCountry: (String) -> Unit,
    val selectedIds: List<String>,
    val favorites: Set<String>,
    val ui: PlayerUi,
    val recordings: List<Recording>,
    val recPlay: RecPlayState,
    val recShuffle: Boolean,
    val weather: WeatherUi,
    val openOfficial: (String?) -> Unit,
    val deleteRecording: (Recording) -> Unit,
    val openCar: () -> Unit,
    /** where the countries are chosen */
    val openCountries: () -> Unit,
    /** is the text opened to be read of the song that sounds now */
    val readerSounds: (Song?) -> Boolean,
) {
    val open: (Destination) -> Unit = m.nav::open
    val back: () -> Unit = m.nav::back
}

/** A switch of the hidden menu. */
internal class HiddenSwitch(val on: Boolean = false, val set: (Boolean) -> Unit = {})

/** The experimental looks of the hidden menu. */
internal data class HiddenLooks(
    val boost: Boolean,
    val onBoost: (Boolean) -> Unit,
    val board: HiddenSwitch,
    val oldCountries: HiddenSwitch,
)

/** What the radio does when another app plays sound. */
internal data class OtherAudioChoice(val mode: OtherAudio.Mode, val onMode: (OtherAudio.Mode) -> Unit, val afterMusic: Boolean, val onAfterMusic: (Boolean) -> Unit)

/** The picture of the app on the home screen. */
internal data class AppIconChoice(val icon: AppIcon, val onIcon: (AppIcon) -> Unit)

/** The header look with its photos (D-151). */
internal data class HeaderLook(
    val ui: HeaderSkinUi,
    val onSkin: (HeaderSkin) -> Unit,
    val onRotate: () -> Unit,
    val onPhoto: (LoadedPhoto) -> Unit,
    val onFollow: (Boolean) -> Unit,
)

/** The screen of a section; the station list (by country, or of one genre) is the default. */
@Composable
internal fun AppSection(under: Destination?, s: RootState, looks: HiddenLooks, look: InterfaceLook, header: HeaderLook, sound: OtherAudioChoice, icon: AppIconChoice) {
    CompositionLocalProvider(LocalScreenPath provides addressOf(under, s)) { SectionScreen(under, s, looks, look, header, sound, icon) }
}

@Composable
private fun SectionScreen(under: Destination?, s: RootState, looks: HiddenLooks, look: InterfaceLook, header: HeaderLook, sound: OtherAudioChoice, icon: AppIconChoice) {
    val m = s.m
    when (under) {
        Destination.Countries -> CountriesSection(s)
        Destination.Schedule -> ScheduleSection(s)
        Destination.Recordings -> RecordingsSection(s)
        Destination.SavedLyrics -> SavedLyricsSection(s)
        Destination.LyricsReader -> LyricsReaderSection(s)
        Destination.Log -> {
            val scan by m.diag.scan.collectAsState()
            DebugScreen(scan = scan, landscape = s.landscape, onBack = s.back, onShare = m.diag::shareLog)
        }
        Destination.Forecast -> ForecastScreen(s.weather, onBack = s.back)
        Destination.WeatherTest -> WeatherTestScreen(s.weather, onSet = m.weather::setTest, onStyle = m.weather::setFrostStyle, onBack = s.back)
        Destination.AiServices -> AiServicesSection(s)
        Destination.CountryRules -> CountryRulesSection(s)
        Destination.Proxy -> ProxySection(s, looks)
        Destination.Settings -> SettingsSection(s, look, header, sound, icon)
        Destination.Eq -> {
            val eq by m.player.eq.collectAsState()
            EqScreen(state = eq, onChange = m.player::setEq, onBack = s.back, onCompare = m.player::compareEq)
        }
        else -> StationsSection(s, header)
    }
}

@Composable
private fun CountriesSection(s: RootState) {
    val vm = s.m.countries
    val syncInfo by vm.syncInfo.collectAsState()
    val syncState by vm.syncState.collectAsState()
    val userMsg by vm.userMsg.collectAsState()
    val userBusy by vm.userBusy.collectAsState()
    CountriesScreen(
        selected = s.selectedIds,
        info = syncInfo,
        state = syncState,
        landscape = s.landscape,
        onBack = s.back,
        onToggle = vm::toggleCountry,
        onSync = vm::syncCountry,
        onSyncAll = vm::syncAllCountries,
        userMsg = userMsg,
        userBusy = userBusy,
        onAddStation = vm::addManualStation,
        onImport = vm::importStationsFile,
        onClearMsg = vm::clearUserMsg,
    )
}

/** The globe, where the countries are chosen. The chosen one is opened: from the settings at home, else where it was asked for. */
@Composable
internal fun GlobeSection(s: RootState) {
    val vm = s.m.countries
    val info by vm.syncInfo.collectAsState()
    val state by vm.syncState.collectAsState()
    val msg by vm.userMsg.collectAsState()
    val busy by vm.userBusy.collectAsState()
    GlobeScreen(
        s.region.regionId, s.landscape, s.region.tabs,
        CountryWork(info, state, msg, busy, vm::refresh, vm::addManualStation, vm::importStationsFile, vm::clearUserMsg),
        onStar = vm::star, onBack = s.back,
    ) { id ->
        if (Destination.Settings in s.nav.entries) s.m.nav.home() else s.back()
        // a guest that has got its star here is one of the favourites now
        if (id != s.region.regionId || s.nav.guest != null) s.onCountry(id)
    }
}

@Composable
internal fun AlarmSection(s: RootState) {
    val vm = s.m.alarm
    val alarm by vm.alarm.collectAsState()
    val again by vm.again.collectAsState()
    val context = LocalContext.current
    val loud = remember { PhoneVolume(context) }
    AlarmScreen(
        alarm, again,
        AlarmActions(vm::change, vm::turn, vm::settle, vm::setStation, vm::setEnabled, { vm.keep(); AlarmService.ring(context, vm.alarm.value.id, test = true) }, vm::cancelAgain, loud::raise, s.back),
        stations = { search, onPick ->
            StationChoice(s.catalog, s.region.tabs, s.catalog.stations.find { it.id == (alarm.stationId ?: s.ui.stationId) }?.region, s.favorites, search, onPick)
        },
        troubles = { AlarmTrouble.find(context) },
        volume = loud::read,
    )
}

@Composable
private fun ScheduleSection(s: RootState) {
    val vm = s.m.recordings
    val plans by vm.plans.collectAsState()
    val running by vm.running.collectAsState()
    val context = LocalContext.current
    ScheduleScreen(
        plans = plans,
        catalog = s.catalog,
        tabs = s.region.tabs,
        playingRegion = s.catalog.stations.find { it.id == s.ui.stationId }?.region,
        favorites = s.favorites,
        landscape = s.landscape,
        onBack = s.back,
        onAdd = vm::addPlan,
        onDelete = vm::deletePlan,
        onToggle = vm::togglePlan,
        onUpdate = vm::updatePlan,
        running = running,
        onStopRunning = { ScheduledRecordingService.stopAll(context) },
    )
}

@Composable
private fun RecordingsSection(s: RootState) {
    val vm = s.m.player
    val search by s.m.recordings.search.collectAsState()
    val words = if (search != null) s.m.recordings.words.collectAsState().value else emptyMap()
    RecordingsScreen(
        words = words,
        search = search,
        onSearch = s.m.recordings::setSearch,
        showPlayer = false,
        recs = s.recordings,
        genres = s.catalog.genres,
        play = s.recPlay,
        landscape = s.landscape,
        onBack = s.back,
        onPlay = vm::playRecording,
        onToggle = vm::toggleRecPlay,
        onPrev = vm::previousRec,
        onNext = vm::nextRec,
        onSeek = vm::seekRec,
        onDelete = s.deleteRecording,
        onSchedule = { s.open(Destination.Schedule) },
        onLyrics = { s.open(Destination.SavedLyrics) },
        shuffle = s.recShuffle,
        onShuffle = vm::setRecShuffle,
    )
}

@Composable
private fun SavedLyricsSection(s: RootState) {
    val vm = s.m.savedLyrics
    val saved by vm.saved.collectAsState()
    val results by vm.results.collectAsState()
    SavedLyricsScreen(
        saved = saved,
        results = results,
        landscape = s.landscape,
        onSearch = vm::search,
        onOpenSaved = { vm.open(it); s.open(Destination.LyricsReader) },
        onOpenHit = { vm.open(it); s.open(Destination.LyricsReader) },
        isSaved = { vm.isSaved(it, saved) },
        onToggleSave = vm::toggleSave,
        onChoose = vm::choose,
        onBack = s.back,
    )
}

/** A saved text opened from the list; a saved recording of the song plays its paragraphs. */
@Composable
private fun LyricsReaderSection(s: RootState) {
    val m = s.m
    val opened by m.savedLyrics.opened.collectAsState()
    val o = opened
    if (o == null) {
        // after process death the opened text is gone: back to the list
        LaunchedEffect(Unit) { s.back() }
        return
    }
    val savedLyrics by m.savedLyrics.saved.collectAsState()
    val listenOffsets by m.listen.offsets.collectAsState()
    val hints by m.lyrics.hints.collectAsState()
    val notes by m.notes.state.collectAsState()
    val translation by m.translation.state.collectAsState()
    val aiConfig by m.ai.config.collectAsState()
    // a saved recording of this song: a tap on a paragraph plays it from there
    val rec = remember(o.song, s.recordings) { RecordingMatch.find(o.song, s.recordings) }
    val settings by m.settings.settings.collectAsState()
    LyricsScreen(
        big = settings.bigLyrics,
        state = LyricsState(song = o.song, lyrics = o.lyrics),
        offsetMs = rec?.let { listenOffsets[it.id] } ?: 0,
        position = { rec?.let { r -> m.player.recPlay.value.takeIf { it.id == r.id }?.posMs?.toLong() } },
        playing = { rec != null && m.player.recPlay.value.let { it.id == rec.id && it.playing } },
        landscape = s.landscape,
        onShift = { d -> rec?.let { m.listen.shift(it.id, d); m.savedLyrics.placed(it.id) } },
        onSetOffset = { v -> rec?.let { m.listen.set(it.id, v); m.savedLyrics.placed(it.id) } },
        onRetry = {},
        onBack = s.back,
        reader = true,
        hints = hints,
        onHintUsed = m.lyrics::hintUsed,
        listenFrom = rec?.let { recordingLabel(it) },
        listenDurationMs = rec?.durationSec?.takeIf { it > 0 }?.let { it * 1000L },
        onPlayClip = { range -> rec?.let { m.player.playClip(it.id, range.startMs, range.endMs) } },
        notes = notes,
        onNote = { k -> m.notes.explain(k, o.song, o.lyrics, translation.language) },
        onNoteAgain = m.notes::again,
        onNoteClose = m.notes::close,
        onNotesSeen = { m.notes.check(o.song, translation.language) },
        saved = m.savedLyrics.isSaved(o.song, savedLyrics),
        onToggleSave = { m.savedLyrics.toggleOpened() },
        translation = translation,
        onBindParagraphs = m.translation::bind,
        onToggleParagraph = m.translation::toggle,
        onTranslateAll = m.translation::toggleAll,
        onLanguage = m.translation::setLanguage,
        aiReady = aiConfig.profiles.isNotEmpty(), onAddKey = { s.open(Destination.AiServices) },
        onEngine = m.translation::setEngine,
        onHintShown = m.translation::hintShown,
        onCar = s.openCar.takeIf { s.readerSounds(o.song) },
    )
}

@Composable
private fun AiServicesSection(s: RootState) {
    val vm = s.m.ai
    val config by vm.config.collectAsState()
    val tests by vm.tests.collectAsState()
    AiServicesScreen(
        config = config, tests = tests,
        onAdd = vm::add, onRemove = vm::remove, onMove = vm::move, onTest = vm::test, onRoute = vm::cycleRoute,
        onRouteAll = vm::setRouteAll, onAutoOpen = vm::setAutoOpen,
        onBack = s.back, showRoutes = s.nav.inHidden,
    )
}

@Composable
private fun CountryRulesSection(s: RootState) {
    val vm = s.m.routing
    val config by vm.config.collectAsState()
    CountryRulesScreen(
        locked = config.lockedRegions.toSet(), tabs = s.selectedIds, profilesCount = config.profiles.size,
        onToggle = vm::setCountryLock, onBack = s.back,
    )
}

@Composable
private fun ProxySection(s: RootState, looks: HiddenLooks) {
    val vm = s.m.routing
    val config by vm.config.collectAsState()
    val tests by vm.tests.collectAsState()
    val aiConfig by s.m.ai.config.collectAsState()
    ProxyScreen(
        config = config, tests = tests,
        onMode = vm::setMode, onImport = vm::importLinks, onRemove = vm::remove, onTest = vm::test,
        onTestAll = vm::testAll,
        lockedCount = config.lockedRegions.size,
        onRules = { s.open(Destination.CountryRules) },
        aiCount = aiConfig.profiles.size,
        onAi = { s.open(Destination.AiServices) },
        onWeatherTest = { s.open(Destination.WeatherTest) },
        boost = looks.boost,
        onBoost = looks.onBoost,
        board = looks.board,
        oldCountries = looks.oldCountries,
        fakeUpdate = LocalUpdates.current?.fake,
        glassFull = HiddenSwitch(s.weather.glassFull, s.m.weather::setGlassFull),
        onBack = s.back,
    )
}

@Composable
private fun SettingsSection(s: RootState, look: InterfaceLook, header: HeaderLook, sound: OtherAudioChoice, icon: AppIconChoice) {
    val vm = s.m.settings
    val diag = s.m.diag
    val weather = s.m.weather
    val settings by vm.settings.collectAsState()
    val sleepEnd by vm.sleepEnd.collectAsState()
    val scan by diag.scan.collectAsState()
    val aiConfig by s.m.ai.config.collectAsState()
    SettingsScreen(
        settings = settings,
        sleepEnd = sleepEnd,
        onQuality = vm::setQuality,
        onBuffer = vm::setBuffer,
        onSleep = vm::setSleepTimer,
        onCrt = vm::setCrt,
        onCrtBand = vm::setCrtBand,
        onCrtJumps = vm::setCrtJumps,
        onCountriesButton = vm::setCountriesButton,
        onRecMode = vm::setRecMode,
        onBigLyrics = vm::setBigLyrics,
        scan = scan,
        onHealthScan = diag::setHealthScan,
        onHideDead = diag::setHideDead,
        onScanNow = diag::scanNow,
        onStopScan = diag::stopScan,
        onDebug = vm::setDebug,
        onOpenLog = { s.open(Destination.Log) },
        alarm = s.m.alarm.shownTime(),
        onAlarm = { s.open(Destination.Alarm) },
        onShareLog = diag::shareLog,
        onCountries = s.openCountries,
        onAdmin = { s.open(Destination.Proxy) },
        onBack = s.back,
        aiCount = aiConfig.profiles.size,
        onAi = { s.open(Destination.AiServices) },
        otherAudio = sound.mode,
        onOtherAudio = sound.onMode,
        afterMusic = sound.afterMusic,
        onAfterMusic = sound.onAfterMusic,
        icon = icon.icon,
        onIcon = icon.onIcon,
        looks = { LookSettings(look) },
        copy = LocalCopyButtons.current?.let { { CopySettings(it) } },
        updates = LocalUpdates.current?.let { u -> { val now by u.updater.state.collectAsState(); UpdateSettings(now.on, now.answer, u.updater::setOn, u.updater::lookNow) } },
        header = { HeaderSkinSettings(header.ui, header.onSkin, header.onFollow) },
        weather = {
            WeatherSettings(s.weather, weather::setEnabled, weather::search, weather::pickCity, weather::stepInterval, weather::setGlass)
        },
    )
}

/** The address of a section: the country over its stations, the screens it belongs to over the others. The home screen and the text page have none. */
@Composable
internal fun addressOf(under: Destination?, s: RootState): ScreenPath? {
    val nav = s.m.nav
    val home = { DebugLog.i("UI", "адрес: на главный экран"); nav.home() }
    return when (under) {
        null, Destination.LyricsReader -> null
        is Destination.Genre, is Destination.Guest -> rememberCountryPath(
            s.catalog, s.region, s.nav.genre, home, s.onCountry,
            onAdd = { id, instead -> s.m.countries.addToMine(id, instead) { nav.leaveGuest() } },
            onOther = { DebugLog.i("UI", "адрес: глобус стран"); nav.open(Destination.Globe) },
        )
        else -> {
            val stack = if (s.nav.top == Destination.Lyrics) s.nav.back() else s.nav
            ScreenPath(home, stack.way.mapNotNull { d -> nameOf(d)?.let { name -> Crumb.Screen(stringResource(name)) { DebugLog.i("UI", "адрес: к экрану $d"); nav.goTo(d) } } })
        }
    }
}

/** The names of the screens other screens belong to. */
@StringRes
private fun nameOf(d: Destination): Int? = when (d) {
    Destination.Settings -> R.string.settings_title
    Destination.Recordings -> R.string.recs_title
    Destination.Proxy -> R.string.proxy_title
    else -> null
}

/** The stations of the chosen country by genre, or of one genre. */
/** One choice for the home screen, the car and a country looked into. */
@Composable
internal fun everywhere(m: AppModels, catalog: Catalog, region: RegionView): Everywhere {
    val settings by m.settings.settings.collectAsState()
    return Everywhere(catalog.stations, region.tabs.map { it.id } + catalog.regions.map { it.id }, settings.favoritesWorld, m.settings::setFavoritesWorld)
}

@Composable
private fun StationsSection(s: RootState, header: HeaderLook) {
    val vm = s.m.player
    val genre = s.region.catalog.genres.find { it.id == s.nav.genre }
    val syncState by s.m.countries.syncState.collectAsState()
    if (genre == null && s.region.guest != null) {
        // the stations have come and the genre is not among them: its genres stay, back leads home
        val syncInfo by s.m.countries.syncInfo.collectAsState()
        val known = s.region.stations.isNotEmpty() || syncInfo[s.region.regionId]?.second == 0
        LaunchedEffect(s.nav.genre, known) { if (known && s.nav.genre != null) s.m.nav.withoutGenres() }
        GuestScreen(
            catalog = s.region.catalog, regionId = s.region.regionId, favorites = s.favorites, currentId = s.ui.stationId, landscape = s.landscape,
            onGenre = { s.open(Destination.Genre(it.id)) }, onPlay = { station, list -> vm.play(station, list) }, onFavorite = vm::toggleFavorite, onOfficial = s.openOfficial,
            sync = syncState[s.region.regionId] ?: CountrySyncState(), onSync = { s.m.countries.syncCountry(s.region.regionId) }, onBack = s.back,
            everywhere = everywhere(s.m, s.catalog, s.region),
        )
    } else if (genre == null) {
        val settings by s.m.settings.settings.collectAsState()
        HomeScreen(
            catalog = s.region.catalog,
            regions = s.region.tabs,
            regionId = s.region.regionId,
            onRegion = s.onRegion,
            favorites = s.favorites,
            currentId = s.ui.stationId,
            landscape = s.landscape,
            onGenre = { s.open(Destination.Genre(it.id)) },
            onSettings = { s.open(Destination.Settings) },
            onCar = s.openCar,
            onRecs = { s.open(Destination.Recordings) },
            onCountries = s.openCountries,
            onPlay = { station, list -> vm.play(station, list) },
            onFavorite = vm::toggleFavorite,
            onOfficial = s.openOfficial,
            header = header.ui,
            onHeaderRotate = header.onRotate,
            onHeaderPhoto = header.onPhoto,
            sync = syncState[s.region.regionId] ?: CountrySyncState(),
            onSync = { s.m.countries.syncCountry(s.region.regionId) },
            countriesButton = settings.countriesButton,
            everywhere = everywhere(s.m, s.catalog, s.region),
        )
    } else {
        GenreScreen(
            genre = genre,
            landscape = s.landscape,
            stations = s.region.stations.filter { genre.id in it.genres },
            favorites = s.favorites,
            currentId = s.ui.stationId,
            onBack = s.back,
            onPlay = { station, list -> vm.play(station, list) },
            onFavorite = vm::toggleFavorite,
            onOfficial = s.openOfficial,
            genres = s.region.catalog.genres.sortedBy { it.order },
            onGenre = { DebugLog.i("UI", "шкала: жанр $it"); s.m.nav.changeGenre(it) },
        )
    }
}
