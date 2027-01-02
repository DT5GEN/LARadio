package app.smradio.ui

import androidx.compose.runtime.setValue
import app.smradio.R
import app.smradio.text.Language
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import app.smradio.BackgroundPolicy
import app.smradio.debug.DebugLog
import app.smradio.lyrics.Song
import app.smradio.playback.OpenedFiles
import app.smradio.playback.OtherAudio
import app.smradio.skins.AppIcon
import app.smradio.playback.rec.Recording
import app.smradio.skins.HeaderSkin
import app.smradio.skins.LoadedPhoto
import app.smradio.text.asString
import app.smradio.ui.nav.Destination
import app.smradio.ui.nav.NavViewModel
import kotlinx.coroutines.delay

/**
 * The main screen: the car screen, or a section screen with the lyrics page over it and the player panel
 * (at the bottom, or around it in landscape). The sections are in [AppSection], the lyrics page in [NowLyricsPage],
 * the panel in [PortraitFrame] and [LandscapeFrame].
 */
@Composable
internal fun AppRoot(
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
    /** the station check and the log */
    diagVm: DiagnosticsViewModel,
    alarmVm: AlarmViewModel,
    /** is the app on screen (lookups ahead stop in the background, [BackgroundPolicy]) */
    isVisible: () -> Boolean = { true },
    /** the style of the digits */
    segments: SegmentStyle = SegmentStyle.OFF,
    onSegments: (SegmentStyle) -> Unit = {},
    /** brighter on the charger (hidden menu, experimental) */
    boost: Boolean = false,
    onBoost: (Boolean) -> Unit = {},
    /** the colour of the whole interface */
    language: Language? = null,
    onLanguage: (Language?) -> Unit = {},
    palette: UiPalette = UiPalette.GREEN,
    onPalette: (UiPalette) -> Unit = {},
    /** the light of the genre dial in the green theme */
    dial: DialLight = DialLight.AMBER,
    onDial: (DialLight) -> Unit = {},
    /** the hearts of the favourites and of the liked photos */
    hearts: HeartLook = HeartLook.RED,
    onHearts: (HeartLook) -> Unit = {},
    /** the press on the clock opens the board of the phone (hidden menu) */
    board: HiddenSwitch = HiddenSwitch(),
    /** the countries are chosen in the old list instead of on the globe (hidden menu) */
    oldCountries: HiddenSwitch = HiddenSwitch(),
    /** what the radio does when another app plays sound */
    otherAudio: OtherAudio.Mode = OtherAudio.Mode.PAUSE,
    onOtherAudio: (OtherAudio.Mode) -> Unit = {},
    /** after music and YouTube it plays again by itself */
    afterMusic: Boolean = true,
    onAfterMusic: (Boolean) -> Unit = {},
    /** the picture of the app on the home screen */
    icon: AppIcon = AppIcon.SUNSET,
    onIcon: (AppIcon) -> Unit = {},
    /** the header look with its photos (D-151) */
    header: HeaderSkinUi = HeaderSkinUi(),
    onHeaderSkin: (HeaderSkin) -> Unit = {},
    onHeaderRotate: () -> Unit = {},
    onHeaderPhoto: (LoadedPhoto) -> Unit = {},
    onHeaderFollow: (Boolean) -> Unit = {},
) {
    val m = remember(vm, settingsVm, routingVm, recordingsVm, countriesVm, lyricsVm, savedLyricsVm, translationVm, listenVm, notesVm, aiVm, weatherVm, navVm, diagVm, alarmVm) {
        AppModels(vm, settingsVm, routingVm, recordingsVm, countriesVm, lyricsVm, savedLyricsVm, translationVm, listenVm, notesVm, aiVm, weatherVm, navVm, diagVm, alarmVm)
    }
    val catalog by vm.catalog.collectAsState()
    val favorites by vm.favorites.collectAsState(initial = emptySet())
    val firstRegions = Language.first(LocalContext.current).firstCountries.let { remember { it } }
    val savedRegion by vm.region.collectAsState(initial = firstRegions.first())
    val selectedIds by vm.selectedRegions.collectAsState(initial = firstRegions)
    val ui by vm.ui.collectAsState()
    val rec by vm.rec.collectAsState()
    val nav by navVm.stack.collectAsState()
    val recordings by recordingsVm.recordings.collectAsState()
    val recPlay by vm.recPlay.collectAsState()
    val recShuffle by vm.recShuffle.collectAsState()
    val lyricsState by lyricsVm.state.collectAsState()
    val weather by weatherVm.state.collectAsState()
    // while a saved song plays, the bottom controls and the lyrics belong to it, not to the radio
    val opened by vm.opened.collectAsState()
    val playingRec = NowPlaying.recording(recPlay, recordings) ?: NowPlaying.recording(recPlay, opened)
    val songNow: () -> Song? = { NowPlaying.song(playingRec, vm::radioSong) }
    // lyrics are looked up ahead for every new song, so "TXT" appears only when there is a text
    // (one small request per song, cached)
    val onScreen = LocalOnScreen.current
    LaunchedEffect(playingRec?.id) {
        while (true) {
            onScreen.awaitOnScreen()
            if (BackgroundPolicy.lyricsAhead(isVisible())) lyricsVm.loadAhead(songNow())
            delay(1_000)
        }
    }
    // a text chosen in the search: the page of the song shows it, a shift found for the old text goes
    LaunchedEffect(Unit) {
        savedLyricsVm.chosen.collect { lyricsVm.show(it.song, it.lyrics); m.listen.forget(it.retimed) }
    }
    val lyricsReady = lyricsState.lyrics?.let { !it.instrumental && (it.lines.isNotEmpty() || !it.plain.isNullOrBlank()) } == true
    val lyricsSynced = lyricsState.lyrics?.lines?.isNotEmpty() == true
    // the previous run crashed: offer to send the report
    CrashDialog()
    // a station held long: share it, make it a favourite
    var heldStation by rememberTurnSaved<String?>("station.held") { null }
    vm.station(heldStation)?.let { station ->
        val shareFrom = LocalContext.current
        StationWindow(
            station, station.id in favorites, onShare = { heldStation = null; shareStation(shareFrom, station) },
            onFavorite = { vm.toggleFavorite(station.id) }, onClose = { heldStation = null },
        )
    }
    val holdStation: (String) -> Unit = { id -> DebugLog.i("UI", "удержание станции $id"); heldStation = id }
    val settings by settingsVm.settings.collectAsState()
    val context = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // read during composition (not inside the lambda): the effect level follows the setting at the moment of the tap
    val crtLevel = settings.crt
    val crtBand = CrtFx.on(settings.crtBand)
    val crtJumps = CrtFx.on(settings.crtJumps)
    SideEffect { CrtFx.level = crtLevel; CrtFx.band = crtBand; CrtFx.jumps = crtJumps }

    val region = RegionView.of(catalog, selectedIds, savedRegion, nav.guest)
    val onRegion: (String) -> Unit = { id ->
        if (id != region.regionId) { navVm.withoutGenres(); navVm.leaveGuest(); vm.setRegion(id); countriesVm.syncIfEmpty(id) }
    }
    // from the address line: the open genre stays when the country has it. A country that is not one of the three is a
    // guest: it lives in the back stack and is saved nowhere
    val onCountry: (String) -> Unit = { id ->
        val own = region.tabs.any { it.id == id }
        DebugLog.i("UI", "адрес: страна $id" + if (own) "" else ", в гостях")
        if (own) {
            if (nav.genre?.let { catalog.hasGenre(id, it) } != true) navVm.withoutGenres()
            navVm.leaveGuest()
            vm.setRegion(id)
        } else navVm.openGuest(id)
        countriesVm.syncIfEmpty(id)
    }
    val back: () -> Unit = navVm::back
    val open: (Destination) -> Unit = navVm::open

    // open lyrics go on in the car, a text opened to be read too if it is of the song that sounds
    val readerSounds: (Song?) -> Boolean = { NowPlaying.sounds(it, lyricsState.song.takeIf { lyricsReady }) }
    val openCar: () -> Unit = {
        navVm.openCar(readerSounds = readerSounds(savedLyricsVm.opened.value?.song))
        DebugLog.i("UI", if (navVm.stack.value.carText) "машина: открыта с текстом" else "машина: открыта со станциями")
    }
    val leaveCar: () -> Unit = {
        navVm.leaveCar()
        DebugLog.i("UI", if (navVm.stack.value.top == Destination.Lyrics) "машина: выход, текст остаётся открыт" else "машина: выход")
    }

    // the car screen handles back itself (its own genre list, then exit)
    BackHandler(enabled = nav.canGoBack && !nav.carScreen) {
        if (nav.top == Destination.Settings) DebugLog.i("UI", "назад: жест или кнопка системы (настройки)")
        back()
    }

    // the weather in the corner (portrait panel, landscape status line, car screen): tap — wipe the glass, hold — forecast
    val showWeather = (weather.enabled || weather.test != null) && weather.shown != null
    fun weatherOf(size: WeatherSize): (@Composable () -> Unit)? =
        if (showWeather) ({ WeatherCorner(weather, onOpen = { open(Destination.Forecast) }, onWipe = weatherVm::toggleWiping, size = size) }) else null

    val deleteRecording: (Recording) -> Unit = { vm.leaveIfPlaying(it); recordingsVm.delete(it) }

    val frame = frameOf(nav)
    if (frame == Frame.BARE && nav.top == Destination.Forecast) {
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
    val songPosition: () -> Long? = {
        NowPlaying.position(playingRec, vm.recPlay.value, vm::radioSong, placed = playingRec != null && playingRec.id in m.listen.offsets.value)
    }
    val songPlaying: () -> Boolean = { NowPlaying.playing(playingRec, vm.recPlay.value, vm.ui.value) }
    if (frame == Frame.CAR) {
        // a recording of the listener's own: the car shows the station behind it, and nothing opens
        CompositionLocalProvider(LocalStationHold provides holdStation.takeIf { playingRec == null }) {
        CarScreen(
            lyrics = carLyrics(m, playingRec, songPosition, songPlaying),
            catalog = region.catalog, favorites = favorites, ui = ui,
            everywhere = everywhere(m, catalog, region),
            regions = region.tabs, regionId = region.regionId, onRegion = onRegion,
            onPlay = { station, list -> vm.play(station, list) },
            onToggle = vm::togglePlay, onGoLive = vm::goLive, onPrev = vm::previous, onNext = vm::next,
            textOpen = nav.carText, onText = navVm::showCarText,
            onExit = leaveCar, onOffer = vm::acceptOffer,
            landscape = landscape,
            rec = rec, onRec = ticking(vm::toggleRecord), onRecs = { open(Destination.CarRecordings) },
            // landscape: big, under ▶, as on the landscape home screen
            weather = weatherOf(if (landscape) WeatherSize.CAR_SIDE else WeatherSize.CAR),
        )
        }
        return
    }

    val openOfficial: (String?) -> Unit = { stationId ->
        catalog.stations.find { it.id == stationId }?.officialPlayer?.let { url ->
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    val state = RootState(
        m = m, nav = nav, landscape = landscape, catalog = catalog, region = region, onRegion = onRegion, onCountry = onCountry,
        selectedIds = selectedIds, favorites = favorites, ui = ui, recordings = recordings, recPlay = recPlay,
        recShuffle = recShuffle, weather = weather, openOfficial = openOfficial, deleteRecording = deleteRecording,
        openCar = openCar, openCountries = { open(if (oldCountries.on) Destination.Countries else Destination.Globe) }, readerSounds = readerSounds,
    )
    if (nav.top == Destination.Globe) {
        GlobeSection(state)
        return
    }
    if (nav.top == Destination.Alarm) {
        CompositionLocalProvider(LocalScreenPath provides addressOf(nav.top, state)) { AlarmSection(state) }
        return
    }
    val looks = HiddenLooks(boost, onBoost, board, oldCountries)
    val look = InterfaceLook(language, onLanguage, segments, onSegments, palette, onPalette, dial, onDial, hearts, onHearts)
    val sound = OtherAudioChoice(otherAudio, onOtherAudio, afterMusic, onAfterMusic)
    val iconChoice = AppIconChoice(icon, onIcon)
    val headerLook = HeaderLook(header, onHeaderSkin, onHeaderRotate, onHeaderPhoto, onHeaderFollow)

    // the search of the recordings: open only on their own screen, and its keyboard takes the place of the panel
    val recSearch by recordingsVm.search.collectAsState()
    LaunchedEffect(nav) { if (Destination.Recordings !in nav.entries) recordingsVm.setSearch(null) }
    val typingSearch = recSearch != null && nav.top == Destination.Recordings && keyboardOpen()

    val body: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            // the lyrics page slides over the screen it was opened from; it leaves as a picture, no longer alive
            AppSection(if (nav.top == Destination.Lyrics) nav.back().top else nav.top, state, looks, look, headerLook, sound, iconChoice)
            CapturedAnimatedVisibility(
                visible = nav.top == Destination.Lyrics,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                NowLyricsPage(
                    m = m,
                    playingRec = playingRec,
                    lyricsReady = lyricsReady,
                    landscape = landscape,
                    songNow = songNow,
                    position = songPosition,
                    playing = songPlaying,
                    onCar = openCar,
                )
            }
        }
    }

    val ownFile = playingRec?.kind == OpenedFiles.KIND
    val shownUi = NowPlaying.shown(ui, playingRec, recPlay, if (ownFile) stringResource(R.string.file_source) else T.REC_SOURCE, if (ownFile) stringResource(R.string.file_info) else T.REC_INFO, recPlay.error?.asString())
    val controls = PlayControls.of(vm, recMode = playingRec != null)
    val lyricsButton = LyricsButton(ready = lyricsReady, synced = lyricsSynced, open = {
        if (Destination.Lyrics !in nav.entries) lyricsVm.load(songNow())
        navVm.toggle(Destination.Lyrics)
    })
    CompositionLocalProvider(LocalStationHold provides holdStation) {
    if (landscape) {
        LandscapeFrame(
            m = m, ui = shownUi, controls = controls, canBack = nav.canGoBack, lyrics = lyricsButton, onCar = openCar,
            onOfficial = { openOfficial(ui.stationId) }, weather = weatherOf(WeatherSize.FAR), content = body,
        )
    } else {
        PortraitFrame(
            m = m, ui = shownUi, controls = controls, recPlay = recPlay, debug = settings.debug, lyrics = lyricsButton,
            onOfficial = { openOfficial(ui.stationId) }, corner = weatherOf(WeatherSize.SMALL), panel = !typingSearch, content = body,
        )
    }
    }
}
