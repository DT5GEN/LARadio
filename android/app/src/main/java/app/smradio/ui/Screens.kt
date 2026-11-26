package app.smradio.ui

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.regionOf
import app.smradio.data.Station
import app.smradio.playback.LiveDelay
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** UI strings (Russian). Move to string resources when a second language is added (open question Q6). */
private object T {
    const val TAGLINE = "ЛОС-АНДЖЕЛЕС / LIVE"
    const val FAVORITES = "ИЗБРАННОЕ"
    const val GENRES = "ЖАНРЫ"
    const val STATIONS_SUFFIX = "ст."
    const val PICK_STATION = "Выберите станцию"
    const val UNAVAILABLE = "Станция недоступна"
    const val OFFICIAL = "Официальный плеер"
    const val BACK = "‹ Назад"
    const val CONNECTING = "Подключение…"
    const val LIVE = "В эфире"
    const val ON_AIR = "ON AIR"
    const val FROM_BUFFER = "ИЗ БУФЕРА"
    const val PAUSED = "ПАУЗА"
    const val HOLD_FOR_LIVE = "удерживайте ▶ — вернуться в эфир"
    const val NO_STREAM = "нет прямого потока"
    const val SETTINGS = "НАСТРОЙКИ"
    const val RECONNECTING = "Переподключение…"
    const val OFFLINE = "Нет сети — ждём…"
}

@Composable
fun AppRoot(vm: PlayerViewModel) {
    val catalog by vm.catalog.collectAsState()
    val favorites by vm.favorites.collectAsState(initial = emptySet())
    val savedRegion by vm.region.collectAsState(initial = "la")
    val ui by vm.ui.collectAsState()
    val eq by vm.eq.collectAsState()
    val rec by vm.rec.collectAsState()
    var genreId by rememberSaveable { mutableStateOf<String?>(null) }
    var showEq by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showRecs by rememberSaveable { mutableStateOf(false) }
    var showSchedule by rememberSaveable { mutableStateOf(false) }
    var showCountries by rememberSaveable { mutableStateOf(false) }
    var showCarRecs by rememberSaveable { mutableStateOf(false) }
    var showLog by rememberSaveable { mutableStateOf(false) }
    var showProxy by rememberSaveable { mutableStateOf(false) }
    var showRules by rememberSaveable { mutableStateOf(false) }
    val proxyConfig by vm.proxyConfig.collectAsState()
    val proxyTests by vm.proxyTests.collectAsState()
    val scan by vm.scan.collectAsState()
    val selectedIds by vm.selectedRegions.collectAsState(initial = listOf("la", "es", "se"))
    val syncInfo by vm.syncInfo.collectAsState()
    val syncState by vm.syncState.collectAsState()
    val userMsg by vm.userMsg.collectAsState()
    val userBusy by vm.userBusy.collectAsState()
    val plans by vm.plans.collectAsState()
    val recordings by vm.recordings.collectAsState()
    val recPlay by vm.recPlay.collectAsState()
    // while a saved song plays, the bottom controls belong to it, not to the radio
    val playingRec = recPlay.id?.let { id -> recordings.find { it.id == id } }
    val recMode = playingRec != null
    val shownUi = if (playingRec != null) ui.copy(
        stationId = ui.stationId ?: "rec",
        stationName = "● ЗАПИСЬ" + playingRec.stationName.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(),
        track = recPlay.error ?: ((playingRec.artist?.let { "$it — " } ?: "") + playingRec.title),
        isPlaying = recPlay.playing, buffering = false, failed = false, reconnecting = false, offline = false,
        info = "ЗАПИСЬ", behindSec = 0, fromRecording = true,
    ) else ui
    val doToggle: () -> Unit = if (recMode) vm::toggleRecPlay else vm::togglePlay
    val doGoLive: (() -> Unit)? = if (recMode) null else vm::goLive
    val doPrev: () -> Unit = if (recMode) vm::previousRec else vm::previous
    val doNext: () -> Unit = if (recMode) vm::nextRec else vm::next
    var carMode by rememberSaveable { mutableStateOf(false) }
    val appContext = LocalContext.current
    var crash by remember { mutableStateOf(app.smradio.debug.CrashReports.pending(appContext)) }
    crash?.let { report ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            containerColor = Panel,
            title = { Text("Прошлый запуск закончился аварийно", color = TextMain) },
            text = {
                Text(
                    report.lineSequence().firstOrNull().orEmpty() + "\n\nОтправьте отчёт разработчику (Telegram, почта): в нём причина и последние события.",
                    color = Muted,
                )
            },
            confirmButton = {
                Text(
                    "ОТПРАВИТЬ ОТЧЁТ", color = Lit, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { try { app.smradio.debug.CrashReports.share(appContext, report) } catch (_: Throwable) { } }.padding(12.dp),
                )
            },
            dismissButton = {
                Text(
                    "ЗАКРЫТЬ", color = Sand, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { app.smradio.debug.CrashReports.dismiss(appContext); crash = null }.padding(12.dp),
                )
            },
        )
    }
    val settings by vm.settings.collectAsState()
    val sleepEnd by vm.sleepEnd.collectAsState()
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
    val onRegion: (String) -> Unit = { id -> if (id != regionId) { genreId = null; vm.setRegion(id) } }

    BackHandler(enabled = genreId != null) { genreId = null }
    BackHandler(enabled = showEq) { showEq = false }
    BackHandler(enabled = showSettings) { app.smradio.debug.DebugLog.i("UI", "назад: жест или кнопка системы (настройки)"); showSettings = false }
    BackHandler(enabled = showLog) { showLog = false }
    BackHandler(enabled = showProxy) { showProxy = false }
    BackHandler(enabled = showRules) { showRules = false }
    BackHandler(enabled = showRecs) { showRecs = false }
    BackHandler(enabled = showSchedule) { showSchedule = false }
    BackHandler(enabled = showCountries) { showCountries = false }
    BackHandler(enabled = carMode && showCarRecs) { showCarRecs = false }

    if (carMode && showCarRecs) {
        RecordingsScreen(
            recs = recordings, genres = catalog.genres, play = recPlay, landscape = landscape,
            onBack = { showCarRecs = false },
            onPlay = vm::playRecording, onToggle = vm::toggleRecPlay, onPrev = vm::previousRec, onNext = vm::nextRec,
            onSeek = vm::seekRec, onDelete = vm::deleteRecording, onSchedule = null,
        )
        return
    }
    if (carMode) {
        CarScreen(
            catalog = regionCatalog, favorites = favorites, ui = ui,
            regions = regions, regionId = regionId, onRegion = onRegion,
            onPlay = { station, list -> vm.play(station, list) },
            onToggle = vm::togglePlay, onGoLive = vm::goLive, onPrev = vm::previous, onNext = vm::next,
            onExit = { carMode = false },
            landscape = landscape,
            rec = rec, onRec = vm::toggleRecord, onRecs = { showCarRecs = true },
        )
        return
    }

    fun openOfficial(stationId: String?) {
        val url = catalog.stations.find { it.id == stationId }?.officialPlayer ?: return
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    val body: @Composable () -> Unit = {
            val genre = regionCatalog.genres.find { it.id == genreId }
            if (showCountries) {
                CountriesScreen(
                    selected = selectedIds,
                    info = syncInfo,
                    state = syncState,
                    landscape = landscape,
                    onBack = { showCountries = false },
                    onToggle = vm::toggleCountry,
                    onSync = vm::syncCountry,
                    onSyncAll = vm::syncAllCountries,
                    userMsg = userMsg,
                    userBusy = userBusy,
                    onAddStation = vm::addManualStation,
                    onImport = vm::importStationsFile,
                    onClearMsg = vm::clearUserMsg,
                )
            } else if (showSchedule) {
                ScheduleScreen(
                    plans = plans,
                    catalog = catalog,
                    landscape = landscape,
                    onBack = { showSchedule = false },
                    onAdd = vm::addPlan,
                    onDelete = vm::deletePlan,
                    onToggle = vm::togglePlan,
                )
            } else if (showRecs) {
                RecordingsScreen(
                    showPlayer = false,
                    recs = recordings,
                    genres = catalog.genres,
                    play = recPlay,
                    landscape = landscape,
                    onBack = { showRecs = false },
                    onPlay = vm::playRecording,
                    onToggle = vm::toggleRecPlay,
                    onPrev = vm::previousRec,
                    onNext = vm::nextRec,
                    onSeek = vm::seekRec,
                    onDelete = vm::deleteRecording,
                    onSchedule = { showSchedule = true },
                )
            } else if (showLog) {
                DebugScreen(scan = scan, landscape = landscape, onBack = { showLog = false }, onShare = vm::shareLog)
            } else if (showRules) {
                CountryRulesScreen(
                    locked = proxyConfig.lockedRegions.toSet(), tabs = selectedIds, profilesCount = proxyConfig.profiles.size,
                    onToggle = vm::setCountryLock, onBack = { showRules = false },
                )
            } else if (showProxy) {
                ProxyScreen(
                    config = proxyConfig, tests = proxyTests,
                    onMode = vm::proxyMode, onImport = vm::proxyImport, onRemove = vm::proxyRemove, onTest = vm::proxyTest,
                    onTestAll = vm::proxyTestAll,
                    lockedCount = proxyConfig.lockedRegions.size,
                    onRules = { showRules = true },
                    onBack = { showProxy = false },
                )
            } else if (showSettings) {
                SettingsScreen(
                    settings = settings,
                    sleepEnd = sleepEnd,
                    onQuality = vm::setQuality,
                    onBuffer = vm::setBuffer,
                    onSleep = vm::setSleepTimer,
                    onCrt = vm::setCrt,
                    onRecMode = vm::setRecMode,
                    scan = scan,
                    onHealthScan = vm::setHealthScan,
                    onHideDead = vm::setHideDead,
                    onScanNow = vm::scanNow,
                    onStopScan = vm::stopScan,
                    onDebug = vm::setDebug,
                    onOpenLog = { showLog = true },
                    onShareLog = vm::shareLog,
                    onCountries = { showCountries = true },
                    onAdmin = { showProxy = true },
                    onBack = { showSettings = false },
                )
            } else if (showEq) {
                EqScreen(state = eq, onChange = vm::setEq, onBack = { showEq = false })
            } else if (genre == null) {
                HomeScreen(
                    catalog = regionCatalog,
                    regions = regions,
                    regionId = regionId,
                    onRegion = onRegion,
                    favorites = favorites,
                    currentId = ui.stationId,
                    landscape = landscape,
                    onGenre = { genreId = it.id },
                    onSettings = { showSettings = true },
                    onCar = { carMode = true },
                    onRecs = { showRecs = true },
                    onCountries = { showCountries = true },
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
                    onBack = { genreId = null },
                    onPlay = { station, list -> vm.play(station, list) },
                    onFavorite = vm::toggleFavorite,
                    onOfficial = ::openOfficial,
                )
            }
    }

    if (landscape) {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density * 0.85f, d.fontScale)) {
            LandscapeShell(
                ui = shownUi,
                eqOn = eq.enabled,
                rec = rec,
                onRec = vm::toggleRecord,
                canBack = showRules || showProxy || showLog || showCountries || showSchedule || showRecs || showSettings || showEq || genreId != null,
                onBack = {
                    when {
                        showCountries -> showCountries = false
                        showSchedule -> showSchedule = false
                        showRecs -> showRecs = false
                        showLog -> showLog = false
                        showRules -> showRules = false
                        showProxy -> showProxy = false
                        showSettings -> showSettings = false
                        showEq -> showEq = false
                        else -> genreId = null
                    }
                },
                onToggle = doToggle,
                onGoLive = doGoLive,
                onPrev = doPrev,
                onNext = doNext,
                onEq = { showEq = true },
                onSettings = { showSettings = true },
                onCar = { carMode = true },
                onRecs = { showRecs = true },
                onOfficial = { openOfficial(ui.stationId) },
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
                    onEq = { showEq = true },
                    rec = rec,
                    onRec = vm::toggleRecord,
                    bufferedSec = vm.bufferedSec,
                    sleepEnd = vm.sleepEnd,
                    debug = settings.debug,
                    onLog = { showLog = true },
                    onCancelArm = vm::cancelArm,
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) { body() }
        }
    }
}

@Composable
private fun HomeScreen(
    catalog: Catalog,
    regions: List<Region>,
    regionId: String,
    onRegion: (String) -> Unit,
    favorites: Set<String>,
    currentId: String?,
    landscape: Boolean,
    onGenre: (Genre) -> Unit,
    onSettings: () -> Unit,
    onCar: () -> Unit,
    onRecs: () -> Unit,
    onCountries: () -> Unit,
    onPlay: (Station, List<Station>) -> Unit,
    onFavorite: (String) -> Unit,
    onOfficial: (String) -> Unit,
) {
    val favStations = catalog.stations.filter { it.id in favorites }
    Column(Modifier.fillMaxSize()) {
    // pinned: title and buttons stay in place, only the lists below scroll
    if (!landscape) HomeHeader(onRecs, onCountries, onCar, onSettings)
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (regions.size > 1) item { RegionTabs(regions, regionId, onRegion) }
        if (favStations.isNotEmpty()) {
            item { SectionTitle(T.FAVORITES) }
            items(favStations, key = { "fav-" + it.id }) { station ->
                StationRow(station, station.id == currentId, true, { onPlay(station, favStations) }, { onFavorite(station.id) }, { onOfficial(station.id) })
            }
        }
        if (catalog.genres.isEmpty()) item {
            Text(
                "В этой стране пока нет станций. Откройте «СТРАНЫ» и нажмите «ОБНОВИТЬ» (нужен интернет).",
                color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        item { SectionTitle(T.GENRES) }
        items(catalog.genres.sortedBy { it.order }.chunked(if (landscape) 3 else 2), key = { row -> row.first().id }) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (genre in row) {
                    GenreTile(
                        genre = genre,
                        count = catalog.stations.count { genre.id in it.genres },
                        modifier = Modifier.weight(1f),
                        onClick = { onGenre(genre) },
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    }
}

@Composable
private fun HomeHeader(onRecs: () -> Unit, onCountries: () -> Unit, onCar: () -> Unit, onSettings: () -> Unit) {
    // the first line (tagline left, clock and battery right) is allowed into the camera cut-out band: the camera sits
    // in the middle and both texts stay at the sides; the title and the buttons start below the cut-out
    val band = topBandHeight()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(T.TAGLINE, color = Sand, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            RetroStatus()
        }
        Spacer(Modifier.height(maxOf(band - 20.dp, 2.dp)))
        Text("Santa Monica Radio", color = Sand, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        // three equal tiles, edge to edge: the same side margins as the lists below, the same gap as the country tabs
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, action) in listOf("ЗАПИСИ" to onRecs, "МАШИНА" to onCar, T.SETTINGS to onSettings)) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(BorderStroke(1.dp, Line), RoundedCornerShape(10.dp))
                        .clickable(onClick = action)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun GenreScreen(
    genre: Genre,
    landscape: Boolean,
    stations: List<Station>,
    favorites: Set<String>,
    currentId: String?,
    onBack: () -> Unit,
    onPlay: (Station, List<Station>) -> Unit,
    onFavorite: (String) -> Unit,
    onOfficial: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (landscape) item {
            Text(genre.nameRu, color = parseColor(genre.color), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        } else item {
            Column(Modifier.topInset().padding(top = 8.dp, bottom = 8.dp)) {
                Text(
                    T.BACK, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onBack).padding(vertical = 10.dp, horizontal = 4.dp),
                )
                Text(genre.nameRu, color = parseColor(genre.color), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text(genre.name, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
        items(stations, key = { it.id }) { station ->
            StationRow(station, station.id == currentId, station.id in favorites, { onPlay(station, stations) }, { onFavorite(station.id) }, { onOfficial(station.id) })
        }
    }
}

@Composable
fun RegionTabs(regions: List<Region>, selectedId: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (r in regions) {
            val on = r.id == selectedId
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .weight(if (r.id == "la") 1.4f else 1f)
                    .clip(shape)
                    .background(if (on) Lit else Panel2)
                    .border(BorderStroke(1.dp, if (on) Lit else Line), shape)
                    .clickable { onSelect(r.id) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                val la = r.id == "la"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (la) CaliforniaFlag()
                    Text(
                        if (la) "Лос-Анджелес" else "${r.flag} ${r.nameRu.ifEmpty { r.name }}",
                        color = if (on) Bg else TextMain, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = if (la) 6.dp else 4.dp, end = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun GenreTile(genre: Genre, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val accent = parseColor(genre.color)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Panel2)
            .border(BorderStroke(1.dp, Line), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .height(76.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(5.dp).fillMaxSize().background(accent))
        Column(Modifier.padding(horizontal = 12.dp)) {
            Text(genre.nameRu, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("$count ${T.STATIONS_SUFFIX}", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
    }
}

@Composable
private fun StationRow(
    station: Station,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onOfficial: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (isCurrent) Lit.copy(alpha = 0.7f) else Line
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Panel2)
            .border(BorderStroke(1.dp, borderColor), shape)
            .clickable(onClick = if (station.playable) onClick else onOfficial)
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            station.frequency.replace(" FM", "").replace(" AM", " AM"),
            color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 17.sp,
            modifier = Modifier.width(78.dp), maxLines = 1,
        )
        Column(Modifier.weight(1f)) {
            Text(station.name, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (station.playable) (station.description ?: "") else T.NO_STREAM,
                color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (isCurrent) Text("●", color = Lit, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
        Box(Modifier.size(48.dp).clickable(onClick = onFavorite), contentAlignment = Alignment.Center) {
            Text(if (isFavorite) "♥" else "♡", color = if (isFavorite) Hot else Muted, fontSize = 22.sp)
        }
    }
}

@Composable
private fun MiniPlayer(
    ui: PlayerUi,
    recPlay: RecPlayState,
    onRecSeek: (Float) -> Unit,
    onRecStop: () -> Unit,
    onToggle: () -> Unit,
    onGoLive: (() -> Unit)?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOfficial: () -> Unit,
    eqOn: Boolean,
    onEq: () -> Unit,
    rec: RecState,
    onRec: () -> Unit,
    bufferedSec: StateFlow<Int>,
    sleepEnd: StateFlow<Long?>,
    debug: Boolean,
    onLog: () -> Unit,
    onCancelArm: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel)
            .border(BorderStroke(1.dp, Line))
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (ui.stationId == null) {
            Text(T.PICK_STATION, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
            return@Column
        }
        if (recPlay.id != null) {
            RecProgress(recPlay, onRecSeek, onRecStop)
        } else {
            InfoLine(ui.info, bufferedSec, sleepEnd, rec, onRec, eqOn, onEq, onCancelArm)
        }
        if (debug) {
            LogConsole(Modifier.fillMaxWidth().height(100.dp).padding(bottom = 8.dp), onLog)
        } else SegmentBars(
            active = ui.isPlaying,
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(bottom = 8.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(lampColor(ui)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(ui.stationName ?: "", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    LiveTag(ui)
                }
                val sub = when {
                    ui.failed -> T.UNAVAILABLE
                    ui.offline -> T.OFFLINE
                    ui.reconnecting -> T.RECONNECTING
                    ui.buffering -> T.CONNECTING
                    pausedBehind(ui) -> T.HOLD_FOR_LIVE
                    ui.track != null -> ui.track
                    ui.isPlaying -> T.LIVE
                    else -> ""
                }
                val subText = if (recPlay.id != null) sub else rec.message ?: sub
                MarqueeText(
                    subText,
                    color = if (ui.failed || recPlay.error != null) ErrorRed else Lit,
                    fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            PlayerButton("⏮", onPrev)
            PlayerButton(if (ui.isPlaying || ui.buffering || ui.reconnecting || ui.offline) "⏸" else "▶", onToggle, big = true, onLongClick = onGoLive)
            PlayerButton("⏭", onNext)
        }
        if (ui.failed) {
            Text(
                T.OFFICIAL, color = Sand, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clickable(onClick = onOfficial).padding(top = 6.dp, bottom = 4.dp),
            )
        }
    }
}

/** Replaces the radio info line while a saved song plays: position, seek bar, and a way back to the radio. */
@Composable
private fun RecProgress(play: RecPlayState, onSeek: (Float) -> Unit, onStop: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(clock(play.posMs / 1000), color = Lit, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        ProgressBar(
            if (play.durMs > 0) play.posMs.toFloat() / play.durMs else 0f, onSeek,
            Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Text(clock(play.durMs / 1000), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        InfoChip("✕ РАДИО", false, Muted, onStop)
    }
}

/** Small LED-style line above the bars: stream info on the left, buffer / sleep timer on the right. */
@Composable
private fun InfoLine(
    info: String,
    bufferedSec: StateFlow<Int>,
    sleepEnd: StateFlow<Long?>,
    rec: RecState,
    onRec: () -> Unit,
    eqOn: Boolean,
    onEq: () -> Unit,
    onCancelArm: () -> Unit = {},
) {
    val buffered by bufferedSec.collectAsState()
    val end by sleepEnd.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) {
        if (end == null) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val parts = buildList {
        if (buffered > 0) add("БУФЕР ${buffered}с")
        end?.let {
            val left = ((it - now) / 1000).coerceAtLeast(0)
            add("СОН %d:%02d".format(left / 60, left % 60))
        }
    }
    val left = when {
        rec.recording -> "● ЗАПИСЬ ${clock(rec.seconds)}" + (rec.title?.let { "  $it" } ?: "")
        rec.armed -> "◌ ЖДУ НОВУЮ ПЕСНЮ ${clock(rec.seconds)}" + (rec.title?.let { " · сейчас: $it" } ?: "")
        else -> info
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            left, color = if (rec.recording) ErrorRed else if (rec.armed) Sand else Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (parts.isNotEmpty() && !rec.recording) {
            Text(parts.joinToString("   "), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1)
        }
        if (rec.armed) InfoChip("✕", false, Muted, onCancelArm)
        InfoChip(if (rec.recording) "■ СТОП" else if (rec.armed) "● СЕЙЧАС" else "● REC", rec.recording || rec.armed, if (rec.recording || rec.canRecord || rec.armed) ErrorRed else Dim, onRec)
        InfoChip("EQ", eqOn, if (eqOn) Lit else Muted, onEq)
    }
}

@Composable
private fun InfoChip(text: String, filled: Boolean, color: Color, onClick: () -> Unit) {
    Text(
        text, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(BorderStroke(1.dp, color.copy(alpha = if (filled) 0.9f else 0.4f)), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

internal fun clock(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

@Composable
internal fun PlayerButton(label: String, onClick: () -> Unit, big: Boolean = false, onLongClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(if (big) 52.dp else 44.dp)
            .clip(CircleShape)
            .background(if (big) Lit else Color.Transparent)
            .then(if (onLongClick != null) Modifier.tapOrHold(onLongClick, onTap = onClick) else Modifier.clickable(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (big) Bg else TextMain, fontSize = if (big) 22.sp else 20.sp)
    }
}


/** True while the stream is paused (or plays from the buffer) well behind the live broadcast. */
private fun behind(ui: PlayerUi) = !ui.fromRecording && LiveDelay.isBehind(ui.behindSec)

private fun pausedBehind(ui: PlayerUi) = behind(ui) && !ui.isPlaying

/** Green lamp = live, amber = the sound comes from the buffer, red = station failed. */
private fun lampColor(ui: PlayerUi): Color = when {
    ui.failed -> ErrorRed
    behind(ui) -> Sand
    ui.isPlaying -> Lit
    else -> Dim
}

/** Small tag next to the station name: ON AIR (live) or the delay while listening to the buffer. */
@Composable
private fun LiveTag(ui: PlayerUi) {
    if (ui.stationId == null || ui.fromRecording || ui.failed || ui.offline || ui.reconnecting || ui.buffering) return
    val (text, color) = when {
        behind(ui) -> (if (ui.isPlaying) T.FROM_BUFFER else T.PAUSED) + " " + LiveDelay.label(ui.behindSec) to Sand
        ui.isPlaying -> T.ON_AIR to Lit
        else -> return
    }
    Text(
        text, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1,
        modifier = Modifier
            .padding(start = 8.dp)
            .border(BorderStroke(1.dp, color.copy(alpha = 0.6f)), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

private fun statusText(ui: PlayerUi): String = when {
    ui.failed -> T.UNAVAILABLE
    ui.offline -> T.OFFLINE
    ui.reconnecting -> T.RECONNECTING
    ui.buffering -> T.CONNECTING
    pausedBehind(ui) -> T.HOLD_FOR_LIVE
    ui.track != null -> ui.track
    ui.isPlaying -> T.LIVE
    else -> ""
}

/**
 * Landscape layout: list on the left (3/4), controls on the right (1/4, under the right thumb),
 * one thin "now playing" line at the very bottom. No visualizer, status bar hidden by MainActivity.
 */
@Composable
private fun LandscapeShell(
    ui: PlayerUi,
    eqOn: Boolean,
    rec: RecState,
    onRec: () -> Unit,
    canBack: Boolean,
    onBack: () -> Unit,
    onToggle: () -> Unit,
    onGoLive: (() -> Unit)?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onEq: () -> Unit,
    onSettings: () -> Unit,
    onCar: () -> Unit,
    onRecs: () -> Unit,
    onOfficial: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Bg).displayCutoutPadding().navigationBarsPadding()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.weight(3f).fillMaxHeight()) { content() }
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // fixed slots: nothing jumps when "back" appears; playback sits at the bottom, under the thumb
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.alpha(if (canBack) 1f else 0f)) {
                        SideButton("‹ НАЗАД", if (canBack) onBack else ({}))
                    }
                    SideButton(if (rec.recording) "■ ${clock(rec.seconds)}" else if (rec.armed) "◌ ЖДУ" else "● REC", onRec, active = rec.recording || rec.armed, danger = true)
                    SideButton("EQ", onEq, active = eqOn)
                    SideButton("ЗАПИСИ", onRecs)
                    SideButton("МАШИНА", onCar)
                    SideButton(T.SETTINGS, onSettings)
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    PlayerButton("⏮", onPrev)
                    PlayerButton(if (ui.isPlaying || ui.buffering || ui.reconnecting || ui.offline) "⏸" else "▶", onToggle, big = true, onLongClick = onGoLive)
                    PlayerButton("⏭", onNext)
                }
            }
        }
        if (ui.stationId != null) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(lampColor(ui)))
                Spacer(Modifier.width(8.dp))
                Text(ui.stationName ?: "", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                LiveTag(ui)
                Spacer(Modifier.width(10.dp))
                MarqueeText(
                    if (rec.recording) "● ЗАПИСЬ ${clock(rec.seconds)}" + (rec.title?.let { "  $it" } ?: "") else rec.message ?: statusText(ui),
                    color = if (ui.failed || rec.recording) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                if (ui.failed) {
                    Text(T.OFFICIAL, color = Sand, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onOfficial).padding(start = 8.dp))
                } else {
                    Text(ui.info, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SideButton(label: String, onClick: () -> Unit, active: Boolean = false, danger: Boolean = false) {
    val shape = RoundedCornerShape(10.dp)
    val accent = if (danger) ErrorRed else Lit
    Box(
        Modifier.fillMaxWidth().clip(shape).background(Panel2).border(BorderStroke(1.dp, if (active) accent.copy(alpha = 0.8f) else Line), shape)
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (active) accent else if (danger) ErrorRed.copy(alpha = 0.8f) else Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}
