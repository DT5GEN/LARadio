package app.smradio

import app.smradio.text.LanguageChoice
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.smradio.alarm.AlarmActivity
import app.smradio.alarm.AlarmRing
import app.smradio.debug.DebugLog
import app.smradio.playback.dsp.SpectrumBus
import app.smradio.ui.AiServicesViewModel
import app.smradio.ui.AlarmViewModel
import app.smradio.ui.AppRoot
import app.smradio.ui.shownTime
import app.smradio.ui.CountriesViewModel
import app.smradio.ui.WeatherGlass
import app.smradio.ui.behindGlass
import app.smradio.ui.outOfFocus
import app.smradio.ui.LocalSegments
import app.smradio.ui.ListenViewModel
import app.smradio.ui.LyricsViewModel
import app.smradio.ui.PlayerViewModel
import app.smradio.ui.RecordingsViewModel
import app.smradio.ui.RetroTheme
import app.smradio.ui.RoutingViewModel
import app.smradio.ui.SavedLyricsViewModel
import app.smradio.ui.SettingsViewModel
import app.smradio.ui.SongNotesViewModel
import app.smradio.ui.TranslationViewModel
import app.smradio.ui.WeatherViewModel

class RadioActivity : ComponentActivity() {
    private val viewModel: PlayerViewModel by viewModels { PlayerViewModel.factory((application as App).container, application) }
    private val diagnosticsViewModel: app.smradio.ui.DiagnosticsViewModel by viewModels { app.smradio.ui.DiagnosticsViewModel.factory((application as App).container, application) }
    private val settingsViewModel: SettingsViewModel by viewModels { SettingsViewModel.factory((application as App).container) }
    private val routingViewModel: RoutingViewModel by viewModels { RoutingViewModel.factory((application as App).container) }
    private val recordingsViewModel: RecordingsViewModel by viewModels { RecordingsViewModel.factory((application as App).container) }
    private val countriesViewModel: CountriesViewModel by viewModels { CountriesViewModel.factory((application as App).container, application) }
    private val lyricsViewModel: LyricsViewModel by viewModels { LyricsViewModel.factory((application as App).container, application) }
    private val savedLyricsViewModel: SavedLyricsViewModel by viewModels { SavedLyricsViewModel.factory((application as App).container) }
    private val translationViewModel: TranslationViewModel by viewModels { TranslationViewModel.factory((application as App).container, application) }
    private val listenViewModel: ListenViewModel by viewModels { ListenViewModel.factory(application) }
    private val songNotesViewModel: SongNotesViewModel by viewModels { SongNotesViewModel.factory((application as App).container) }
    private val aiServicesViewModel: AiServicesViewModel by viewModels { AiServicesViewModel.factory((application as App).container) }
    private val weatherViewModel: WeatherViewModel by viewModels { WeatherViewModel.factory((application as App).container, application) }
    private val alarmViewModel: AlarmViewModel by viewModels { AlarmViewModel.factory(application as App) }
    private val navViewModel: app.smradio.ui.nav.NavViewModel by viewModels()
    private val sharedStationViewModel: app.smradio.ui.SharedStationViewModel by viewModels { app.smradio.ui.SharedStationViewModel.factory((application as App).container) }
    private val openedFilesViewModel: app.smradio.ui.OpenedFilesViewModel by viewModels { app.smradio.ui.OpenedFilesViewModel.factory((application as App).container) }
    private val settingsCopyViewModel: app.smradio.ui.SettingsCopyViewModel by viewModels { app.smradio.ui.SettingsCopyViewModel.factory(application as App) }
    private val sendViewModel: app.smradio.ui.SendViewModel by viewModels { app.smradio.ui.SendViewModel.factory(application as App) }
    private val headerSkinViewModel: app.smradio.ui.HeaderSkinViewModel by viewModels { app.smradio.ui.HeaderSkinViewModel.factory((application as App).container) }

    /** keeps the screen on while playing on the charger or in landscape, brighter on the charger (D-125) */
    private val screenKeeper by lazy {
        app.smradio.display.ScreenKeeper(
            this,
            playing = { viewModel.ui.value.isPlaying || viewModel.recPlay.value.playing },
            boost = { displayPrefs.boostOnCharge },
        )
    }

    /** the look settings: colour, segment display, brighter on the charger */
    private val displayPrefs by lazy { app.smradio.display.DisplayPrefs(this) }

    /** the microphone for "breathe on the glass" (only while listening, a few seconds) */
    private val breathMic by lazy { app.smradio.weather.BreathMic(applicationContext) }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* playback works without it */ }

    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(LanguageChoice.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        // the interface colour before the first frame, so the app does not flash green first
        app.smradio.ui.ThemePalette.current = displayPrefs.palette
        app.smradio.ui.ButtonSide.apply { val kept = displayPrefs; left = kept.buttonsLeft; keep = { kept.buttonsLeft = it } }
        setContent {
            RetroTheme {
                // the segment display style: numbers in the DSEG font
                var segments by remember { mutableStateOf(displayPrefs.segments) }
                // read anew when the texts change: it may be chosen in the settings of the phone
                val texts = app.smradio.text.language()
                var spoken by remember(texts) { mutableStateOf((application as App).language.chosen) }
                var dial by remember { mutableStateOf(displayPrefs.dial) }
                var hearts by remember { mutableStateOf(displayPrefs.hearts) }
                var boost by remember { mutableStateOf(displayPrefs.boostOnCharge) }
                var clockBoard by remember { mutableStateOf(displayPrefs.clockBoard) }
                var oldCountries by remember { mutableStateOf(displayPrefs.oldCountries) }
                val palette = app.smradio.ui.ThemePalette.current
                // another app's sound: pause or duck the radio; the service reads the same choice
                val otherAudioChoice = remember { app.smradio.playback.SharedOtherAudio(this) }
                var otherAudio by remember { mutableStateOf(otherAudioChoice.mode) }
                var afterMusic by remember { mutableStateOf(otherAudioChoice.afterMusic) }
                val launcherIcon = remember { app.smradio.display.LauncherIcon(this) }
                var icon by remember { mutableStateOf(launcherIcon.icon) }
                val header by headerSkinViewModel.state.collectAsState()
                val updates = (application as App).container.updates
                val updateStore = (application as App).container.updateStore
                var fakeUpdate by remember { mutableStateOf(updateStore.fake) }
                val updateTools = app.smradio.ui.Updates(updates, if (!BuildConfig.DEBUG) null else app.smradio.ui.HiddenSwitch(fakeUpdate) { fakeUpdate = it; updateStore.fake = it; if (it) updates.lookNow() else updates.forget() })
                val canUndoCopy by settingsCopyViewModel.canUndo.collectAsState()
                val copyButtons = app.smradio.ui.rememberCopyButtons(settingsCopyViewModel, canUndoCopy, ::startAnew)
                CompositionLocalProvider(app.smradio.ui.LocalSendSong provides sendViewModel::open, app.smradio.ui.LocalCopyButtons provides copyButtons, app.smradio.ui.LocalUpdates provides updateTools, LocalSegments provides segments, app.smradio.ui.LocalDialLight provides dial, app.smradio.ui.LocalHearts provides hearts, app.smradio.ui.LocalOnScreen provides (application as App).container.visibility.visible, app.smradio.ui.LocalBackdrop provides remember { app.smradio.ui.Backdrop() }) {
                    app.smradio.ui.UnderSystemBar {
                        val behind = remember { app.smradio.ui.BehindGlass() }
                        val backdrop = app.smradio.ui.LocalBackdrop.current
                        Box(Modifier.fillMaxSize().behindGlass(behind)) {
                            // a window or a photo held open is in focus, the screen behind it is not
                            Box(Modifier.fillMaxSize().outOfFocus(backdrop.covered || header.viewing != null)) {
                                val nav by navViewModel.stack.collectAsState()
                                val openAlarm = { DebugLog.i("UI", "будильник: открыт с часов"); val alarm = app.smradio.ui.nav.Destination.Alarm; if (alarm in nav.entries) navViewModel.goTo(alarm) else navViewModel.open(alarm) }
                                val turned = app.smradio.ui.isLandscape()
                                val update by updates.state.collectAsState()
                                val sign = if (update.sign && app.smradio.ui.updateSignShown(nav)) remember(update.moves) { app.smradio.ui.UpdateSign(update.moves, updates::open) } else null
                                val rings = alarmViewModel.shownTime()
                                val bell = if (rings != null && app.smradio.ui.updateSignShown(nav)) remember(rings) { app.smradio.ui.BellSign(rings, openAlarm) } else null
                                CompositionLocalProvider(app.smradio.ui.LocalUpdateSign provides sign, app.smradio.ui.LocalBellSign provides bell) { app.smradio.ui.WithClock(app.smradio.ui.clockShown(turned), brand = app.smradio.ui.brandShown(turned, nav), onBrand = navViewModel::home, pressed = !nav.carScreen, board = clockBoard, inHeader = app.smradio.ui.headerClockShown(turned, nav), alarm = app.smradio.ui.BoardAlarm(rings, openAlarm)) { AppRoot(viewModel, settingsViewModel, routingViewModel, recordingsViewModel, countriesViewModel, lyricsViewModel, savedLyricsViewModel, translationViewModel, listenViewModel, songNotesViewModel, aiServicesViewModel, weatherViewModel, navViewModel, diagnosticsViewModel, alarmViewModel,
                                    isVisible = { (application as App).container.visibility.visible.value },
                                    segments = segments,
                                    onSegments = {
                                        segments = it
                                        displayPrefs.segments = it
                                        DebugLog.i("Settings", "табло: ${it.name}")
                                    },
                                    language = spoken,
                                    onLanguage = {
                                        DebugLog.i("Settings", "язык: ${it?.tag ?: "как в телефоне"}")
                                        spoken = it
                                        (application as App).language.choose(it)
                                        // Android 13 and newer change the texts of an open screen themselves
                                        if (Build.VERSION.SDK_INT < 33) recreate()
                                    },
                                    palette = palette,
                                    onPalette = {
                                        app.smradio.ui.ThemePalette.current = it
                                        displayPrefs.palette = it
                                        DebugLog.i("Settings", "цвет интерфейса: ${it.name}")
                                    },
                                    dial = dial,
                                    onDial = {
                                        dial = it
                                        displayPrefs.dial = it
                                        DebugLog.i("Settings", "шкала жанров: ${it.name}")
                                    },
                                    hearts = hearts,
                                    onHearts = {
                                        hearts = it
                                        displayPrefs.hearts = it
                                        DebugLog.i("Settings", "сердечки: ${it.name}")
                                    },
                                    boost = boost,
                                    onBoost = {
                                        boost = it
                                        displayPrefs.boostOnCharge = it
                                        DebugLog.i("Settings", "ярче на зарядке: $it")
                                        screenKeeper.check()
                                    },
                                    board = app.smradio.ui.HiddenSwitch(clockBoard) {
                                        clockBoard = it
                                        displayPrefs.clockBoard = it
                                        DebugLog.i("Settings", "табло по нажатию на часы: $it")
                                    },
                                    oldCountries = app.smradio.ui.HiddenSwitch(oldCountries) {
                                        oldCountries = it
                                        displayPrefs.oldCountries = it
                                        DebugLog.i("Settings", "старый выбор стран: $it")
                                    },
                                    header = header,
                                    onHeaderSkin = headerSkinViewModel::setSkin,
                                    onHeaderRotate = headerSkinViewModel::rotate,
                                    onHeaderPhoto = headerSkinViewModel::open,
                                    onHeaderFollow = headerSkinViewModel::setFollow,
                                    otherAudio = otherAudio,
                                    onOtherAudio = {
                                        otherAudio = it
                                        otherAudioChoice.mode = it
                                        DebugLog.i("Settings", "чужой звук: ${it.name}")
                                    },
                                    afterMusic = afterMusic,
                                    onAfterMusic = {
                                        afterMusic = it
                                        otherAudioChoice.afterMusic = it
                                        DebugLog.i("Settings", "после музыки и YouTube: ${if (it) "продолжать" else "ждать нажатия"}")
                                    },
                                    icon = icon,
                                    onIcon = {
                                        icon = it
                                        DebugLog.i("Settings", "иконка: ${it.name}")
                                        launcherIcon.icon = it
                                    }) } }
                            }
                            // a header photo held open big, over everything but the weather glass (D-155)
                            app.smradio.ui.PhotoViewer(header.viewing, header.liked, headerSkinViewModel::toggleLike, headerSkinViewModel::close) { video, onPlaying ->
                                app.smradio.ui.PhotoVideo(video, (application as App).container.header.videoPlayers, onPlaying)
                            }
                        }
                        SharedStation()
                        FilesProblem()
                        SettingsCopy()
                        SendSong()
                        UpdateOffer()
                        // the weather glass lies over every screen, the settings and the weather test included
                        val weather by weatherViewModel.state.collectAsState()
                        WeatherGlass(weather, weatherViewModel::stopWiping, breathMic, behind, weatherViewModel.glass)
                    }
                }
            }
        }
        applySystemBars()
        handleVoiceSearch(intent)
        handleLink(intent, restored = savedInstanceState != null)
        handleFiles(intent, restored = savedInstanceState != null)
        handleUpdate(intent, restored = savedInstanceState != null)
        screenKeeper.start()
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        screenKeeper.touched()
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleVoiceSearch(intent)
        handleLink(intent, restored = false)
        handleFiles(intent, restored = false)
        handleUpdate(intent, restored = false)
    }

    /** A link of a shared station (D-228). */
    private fun handleLink(intent: android.content.Intent?, restored: Boolean) {
        app.smradio.ui.SharedStationViewModel.addressOf(intent, restored)?.let(sharedStationViewModel::open)
    }

    /** "Open with" and "Share" of another app: its audio files (D-237). */
    private fun handleFiles(intent: android.content.Intent?, restored: Boolean) {
        app.smradio.playback.OpenedFiles.asked(intent, restored, packageName)?.let { openedFilesViewModel.open(it, viewModel::playOpened) }
    }

    private fun startAnew() = app.smradio.ui.startAnew(this)

    /** The window of the copy of the settings; it waits while the alarm rings. */
    @androidx.compose.runtime.Composable
    private fun SettingsCopy() {
        val copy by settingsCopyViewModel.state.collectAsState()
        val ring by AlarmRing.now.collectAsState()
        copy?.takeIf { ring == null }?.let { app.smradio.ui.CopyWindow(it, { settingsCopyViewModel.restore(::startAnew) }, { settingsCopyViewModel.undo(::startAnew) }, settingsCopyViewModel::close) }
    }

    /** Sending a recording; it waits while the alarm rings. */
    @androidx.compose.runtime.Composable
    private fun SendSong() {
        val send by sendViewModel.state.collectAsState()
        val ring by AlarmRing.now.collectAsState()
        val rec by viewModel.rec.collectAsState()
        androidx.compose.runtime.SideEffect { sendViewModel.hush = viewModel::hush; sendViewModel.unhush = viewModel::unhush }
        val ui = send?.takeIf { ring == null } ?: return
        app.smradio.ui.SendPages(ui, sendViewModel, listenViewModel, savedLyricsViewModel)
        if (ui.step != app.smradio.ui.SendUi.Step.SYNC && ui.step != app.smradio.ui.SendUi.Step.FIND && !app.smradio.ui.CarPages(sendViewModel)) app.smradio.ui.SendWindow(ui, sendViewModel, recording = rec.recording)
    }

    /** Why a file does not play; it waits while the alarm rings. */
    @androidx.compose.runtime.Composable
    private fun FilesProblem() {
        val problem by openedFilesViewModel.problem.collectAsState()
        val ring by AlarmRing.now.collectAsState()
        problem?.takeIf { ring == null }?.let { app.smradio.ui.OpenedFilesWindow(it, openedFilesViewModel::close) }
    }

    /** The notification of a download leads to the window of the update. */
    private fun handleUpdate(intent: android.content.Intent?, restored: Boolean) {
        if (intent?.getBooleanExtra(app.smradio.update.UpdateNotes.OPEN, false) != true) return
        intent.removeExtra(app.smradio.update.UpdateNotes.OPEN)
        if (!restored) (application as App).container.updates.open()
    }

    private var notesAllowed by mutableStateOf(true)

    /** The window of an update; it waits while the alarm rings. */
    @androidx.compose.runtime.Composable
    private fun UpdateOffer() {
        val updates = (application as App).container.updates
        val update by updates.state.collectAsState()
        val ring by AlarmRing.now.collectAsState()
        val language = app.smradio.text.language().tag
        update.fresh?.takeIf { ring == null }?.let { app.smradio.ui.UpdatedWindow(it, language, updates::read) }
        val info = update.info?.takeIf { update.open && ring == null } ?: return
        val sounds by (application as App).container.sounds.collectAsState()
        app.smradio.ui.UpdateWindow(
            update,
            app.smradio.ui.UpdateFacts(updates.version, remember(info) { updates.file(info).size }, language, metered = remember(update.stage) { !updates.unmetered() }, plays = sounds, notes = notesAllowed),
            app.smradio.ui.UpdateActions(updates::go, updates::later, updates::cancel, allow = { app.smradio.ui.openInstallSettings(this) }, close = updates::close, allowNotes = { app.smradio.ui.openNoteSettings(this) }),
        )
    }

    /** The window of a shared station, over any screen, the car included; it waits while the alarm rings. */
    @androidx.compose.runtime.Composable
    private fun SharedStation() {
        val shared by sharedStationViewModel.state.collectAsState()
        val ring by AlarmRing.now.collectAsState()
        val ui = shared?.takeIf { ring == null } ?: return
        val playing by viewModel.ui.collectAsState()
        val rec by viewModel.rec.collectAsState()
        val favorites by viewModel.favorites.collectAsState(emptySet())
        val tabs by viewModel.selectedRegions.collectAsState(emptyList())
        val sounds = playing.isPlaying || playing.buffering
        app.smradio.ui.SharedStationWindow(
            ui,
            now = app.smradio.ui.SoundsNow(playing.stationName.takeIf { sounds }, playing.stationId.takeIf { sounds }, remember(rec) { viewModel.recWhenSwitched() }),
            favorite = ui.station?.id in favorites, mine = ui.station?.region in tabs,
            onPlay = { sharedStationViewModel.take { DebugLog.i("Share", "включить ${it.id}"); viewModel.playInGenre(it); sharedStationViewModel.close() } },
            onFavorite = { sharedStationViewModel.take { viewModel.toggleFavorite(it.id) } },
            onRetry = sharedStationViewModel::retry, onClose = sharedStationViewModel::close,
        )
    }

    /** "Play Power 106" from the voice assistant (MEDIA_PLAY_FROM_SEARCH). */
    private fun handleVoiceSearch(intent: android.content.Intent?) {
        if (intent?.action != android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        viewModel.playFromSearch(intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty())
    }

    /** Landscape = car / dock use: hide the status bar (swipe from the top edge shows it briefly). */
    private fun applySystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        // the status bar (white icons, system clock) does not fit the CRT look: hide it everywhere,
        // a swipe from the top edge still shows it for a moment. Time / battery are drawn by the app (RetroStatus).
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    override fun onStart() {
        super.onStart()
        SpectrumBus.appForeground = true
        (application as App).container.visibility.set(true)
        app.smradio.update.UpdateNotes.opened(this)
        // it rings, and with the notifications forbidden nothing else leads to its buttons
        if (AlarmRing.now.value != null) startActivity(android.content.Intent(this, AlarmActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        // the filming has put the text right, or has chosen not to show it
        listenViewModel.refresh()
        sendViewModel.refresh()
        // the icon of the app has thrown the filming away from above this screen
        (application as App).container.clip.takeIf { it.ask != null }?.let { app.smradio.clip.FilmActivity.again(this) }
        // back from the settings of the phone, where the install is allowed
        (application as App).container.updates.back()
        // or where the notifications are
        notesAllowed = app.smradio.update.UpdateNotes.allowed(this)
    }

    override fun onStop() {
        SpectrumBus.appForeground = false
        (application as App).container.visibility.set(false)
        super.onStop()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
