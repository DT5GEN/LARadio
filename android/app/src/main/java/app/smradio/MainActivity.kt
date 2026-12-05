package app.smradio

import androidx.core.content.edit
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
import app.smradio.playback.dsp.SpectrumBus
import app.smradio.ui.AiServicesViewModel
import app.smradio.ui.AppRoot
import app.smradio.ui.CountriesViewModel
import app.smradio.ui.GlassOverlay
import app.smradio.ui.LocalSegments
import app.smradio.ui.SegmentStyle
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

class MainActivity : ComponentActivity() {
    private val viewModel: PlayerViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels { SettingsViewModel.factory((application as App).container) }
    private val routingViewModel: RoutingViewModel by viewModels { RoutingViewModel.factory((application as App).container) }
    private val recordingsViewModel: RecordingsViewModel by viewModels { RecordingsViewModel.factory((application as App).container) }
    private val countriesViewModel: CountriesViewModel by viewModels { CountriesViewModel.factory((application as App).container, application) }
    private val lyricsViewModel: LyricsViewModel by viewModels { LyricsViewModel.factory((application as App).container) }
    private val savedLyricsViewModel: SavedLyricsViewModel by viewModels { SavedLyricsViewModel.factory((application as App).container) }
    private val translationViewModel: TranslationViewModel by viewModels { TranslationViewModel.factory((application as App).container, application) }
    private val listenViewModel: ListenViewModel by viewModels { ListenViewModel.factory(application) }
    private val songNotesViewModel: SongNotesViewModel by viewModels { SongNotesViewModel.factory((application as App).container) }
    private val aiServicesViewModel: AiServicesViewModel by viewModels { AiServicesViewModel.factory((application as App).container) }
    private val weatherViewModel: WeatherViewModel by viewModels { WeatherViewModel.factory((application as App).container, application) }
    private val navViewModel: app.smradio.ui.nav.NavViewModel by viewModels()

    /** keeps the screen on while playing on the charger or in landscape, brighter on the charger (D-125) */
    private val screenKeeper by lazy {
        app.smradio.display.ScreenKeeper(
            this,
            playing = { viewModel.ui.value.isPlaying || viewModel.recPlay.value.playing },
            boost = { getSharedPreferences(app.smradio.display.ScreenKeeper.PREFS, MODE_PRIVATE).getBoolean(app.smradio.display.ScreenKeeper.BOOST_KEY, false) },
        )
    }

    /** the microphone for "breathe on the glass" (only while listening, a few seconds) */
    private val breathMic by lazy { app.smradio.weather.BreathMic(applicationContext) }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* playback works without it */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        // the interface colour before the first frame, so the app does not flash green first
        app.smradio.ui.ThemePalette.current = app.smradio.ui.UiPalette.of(getSharedPreferences("display", MODE_PRIVATE).getString(PALETTE_KEY, null))
        setContent {
            RetroTheme {
                // the segment display style (experimental, hidden menu): numbers in the DSEG font
                val display = remember { getSharedPreferences("display", MODE_PRIVATE) }
                var segments by remember { mutableStateOf(SegmentStyle.of(display.getString("segments", null))) }
                var boost by remember { mutableStateOf(display.getBoolean(app.smradio.display.ScreenKeeper.BOOST_KEY, false)) }
                val palette = app.smradio.ui.ThemePalette.current
                // another app's sound: duck or pause the radio (experimental, hidden menu); the service reads the same prefs
                val audioPrefs = remember { getSharedPreferences(app.smradio.playback.PlaybackService.AUDIO_PREFS, MODE_PRIVATE) }
                var otherAudio by remember { mutableStateOf(app.smradio.playback.OtherAudio.Mode.of(audioPrefs.getString(app.smradio.playback.PlaybackService.OTHER_AUDIO_KEY, null))) }
                CompositionLocalProvider(LocalSegments provides segments, app.smradio.ui.LocalOnScreen provides (application as App).container.visibility.visible) {
                    Box(Modifier.fillMaxSize()) {
                        AppRoot(viewModel, settingsViewModel, routingViewModel, recordingsViewModel, countriesViewModel, lyricsViewModel, savedLyricsViewModel, translationViewModel, listenViewModel, songNotesViewModel, aiServicesViewModel, weatherViewModel, navViewModel,
                            isVisible = { (application as App).container.visibility.visible.value },
                            segments = segments,
                            onSegments = {
                                segments = it
                                display.edit { putString("segments", it.name) }
                                app.smradio.debug.DebugLog.i("Settings", "табло: ${it.name}")
                            },
                            palette = palette,
                            onPalette = {
                                app.smradio.ui.ThemePalette.current = it
                                display.edit { putString(PALETTE_KEY, it.name) }
                                app.smradio.debug.DebugLog.i("Settings", "цвет интерфейса: ${it.name}")
                            },
                            boost = boost,
                            onBoost = {
                                boost = it
                                display.edit { putBoolean(app.smradio.display.ScreenKeeper.BOOST_KEY, it) }
                                app.smradio.debug.DebugLog.i("Settings", "ярче на зарядке: $it")
                                screenKeeper.check()
                            },
                            otherAudio = otherAudio,
                            onOtherAudio = { otherAudio = it; audioPrefs.edit { putString(app.smradio.playback.PlaybackService.OTHER_AUDIO_KEY, it.name) } })
                        // the weather glass lies over every screen, the settings and the weather test included
                        val weather by weatherViewModel.state.collectAsState()
                        GlassOverlay(weather.shownGlass, weather.frostStyle, weather.wiping, weatherViewModel::stopWiping, breathMic)
                    }
                }
            }
        }
        applySystemBars()
        handleVoiceSearch(intent)
        screenKeeper.start()
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        screenKeeper.touched()
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleVoiceSearch(intent)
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

    /** internal: the playback service reads the palette too, for the player cover (D-143) */
    internal companion object {
        const val PALETTE_KEY = "palette"
    }
}
