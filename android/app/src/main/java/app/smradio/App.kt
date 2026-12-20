package app.smradio

import androidx.core.content.edit
import android.app.Application
import android.content.Context
import app.smradio.data.CatalogRepository
import app.smradio.data.Prefs
import app.smradio.data.SettingsController
import app.smradio.data.PersistentSettings
import app.smradio.data.SettingsRepository
import app.smradio.data.SleepTimer
import app.smradio.playback.NetworkMonitor
import app.smradio.schedule.ScheduleStore
import app.smradio.playback.rec.BackgroundRecordingService
import app.smradio.playback.rec.RecKeepAlive
import app.smradio.playback.rec.RecordingStore
import app.smradio.playback.rec.TrackRecorder
import app.smradio.playback.dsp.EqController
import app.smradio.data.HealthScanner
import app.smradio.debug.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import app.smradio.lyrics.songLengthMs
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Manual dependency container (the project is small, no DI framework needed). */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AppContainer(context: Context) {
    /** hidden feature: stations blocked for the user go through his own proxy (see ProxyRouter) */
    val proxy = app.smradio.data.ProxyRouter(context.applicationContext)
    val http: OkHttpClient = OkHttpClient.Builder()
        .dns(app.smradio.data.FallbackDns(OkHttpClient()))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(app.smradio.data.ProxyFallbackInterceptor(proxy))
        .build()
        .also { proxy.base = it }
    val catalogRepo = CatalogRepository(context.applicationContext, http).also { r ->
        proxy.indexStations(r.full)
        r.onComposed = { proxy.indexStations(it) }
    }
    val prefs = Prefs(context.applicationContext)
    val displayPrefs = app.smradio.display.DisplayPrefs(context.applicationContext)
    /** free photos of Los Angeles for the header (D-151), loaded only once a look with photos is chosen */
    val headerPhotos = app.smradio.skins.CommonsPhotoRepository(context.applicationContext, http)
    /** Defaults until [appScope] has read the saved values (a few ms after start); observers react to the change. */
    val eq = EqController()
    val settings = SettingsController(app.smradio.data.Settings())
    val sleep = SleepTimer()
    val net = NetworkMonitor(context.applicationContext)
    /** short videos of some places in an open header photo (D-176), only over Wi-Fi */
    val headerVideos = app.smradio.skins.CommonsVideoRepository(context.applicationContext, http, unmetered = { net.isUnmetered })
    val videoPlayers = app.smradio.skins.VideoPlayers(context.applicationContext, http)
    val recordings = RecordingStore(context.applicationContext)
    // a whole-song recording asks the lyrics database how long the song is, to stop near its end when the station
    // sends no next title (D-136); the answer is usually already cached by the lyrics look-ahead
    val recorder = TrackRecorder(
        context.applicationContext, recordings, http,
        songLength = { title, done ->
            appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                done(try { app.smradio.lyrics.TrackName.parse(title)?.let { lrclib.find(it) }?.songLengthMs() } catch (_: Throwable) { null })
            }
        },
        // a song recorded again is liked: its text goes to the saved lyrics, no AI request (D-154)
        likedAgain = { title ->
            appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val song = app.smradio.lyrics.TrackName.parse(title) ?: return@launch
                val result = try { lyricsQuickSave.saveText(song) } catch (t: Throwable) { null }
                app.smradio.debug.DebugLog.i("Lyrics", "текст песни, записанной снова: ${result ?: "ошибка"} · ${song.artist} — ${song.title}")
            }
        },
    )
    val schedule = ScheduleStore(context.applicationContext)
    /** scheduled recordings running now, for the screens (D-135) */
    val runningShows = app.smradio.schedule.RunningShows()
    // not the cache folder: on a full phone the system empties it, and the texts are gone when there is no network (D-174)
    private val lrclib = app.smradio.lyrics.LrclibLyrics(
        http,
        java.io.File(context.applicationContext.noBackupFilesDir, "lyrics").also { dir ->
            if (!dir.exists()) java.io.File(context.applicationContext.cacheDir, "lyrics").renameTo(dir)
        },
    )
    val lyricsSearch: app.smradio.lyrics.LyricsSearch = lrclib
    val translator: app.smradio.lyrics.Translator by lazy { app.smradio.lyrics.MlKitTranslator() }
    /** starred lyrics: in files, not cache (the system may clear the cache) */
    val savedLyrics: app.smradio.lyrics.SavedLyricsLibrary =
        app.smradio.lyrics.FileSavedLyricsLibrary(java.io.File(context.applicationContext.filesDir, "saved-lyrics.json"))
    /** the text of the song that plays: the saved one first, then the database */
    val lyrics: app.smradio.lyrics.LyricsRepository = app.smradio.lyrics.SavedFirstLyrics(savedLyrics, lrclib)

    /** AI services for "the meaning of the song" and "the detailed analysis" (hidden screen; keys only on the phone) */
    val aiConfig: app.smradio.ai.AiConfigStore =
        app.smradio.ai.FileAiConfigStore(java.io.File(context.applicationContext.filesDir, "ai.json"))
    /** answers take tens of seconds and must not go through the station proxy fallback with its short timeouts */
    val aiAsk: app.smradio.ai.AiAsk by lazy {
        val direct = http.newBuilder().apply { interceptors().clear() }
            .readTimeout(150, TimeUnit.SECONDS).callTimeout(180, TimeUnit.SECONDS).build()
        app.smradio.ai.HttpAiAsk(
            client = { way ->
                if (way < 0) direct
                // a service that refuses the country is asked again through the user's VPN profiles
                else proxy.clientThrough(way).newBuilder().readTimeout(150, TimeUnit.SECONDS).callTimeout(180, TimeUnit.SECONDS).build()
            },
            vpnCount = { proxy.profileCount },
        )
    }
    /** lyrics translated by meaning by the same services (the choice "✦ ИИ" on the lyrics page) */
    val aiTranslator: app.smradio.lyrics.Translator by lazy { app.smradio.ai.AiTranslator({ aiConfig.config.value.profiles }, aiAsk) }
    val songExplainer: app.smradio.ai.SongExplainer by lazy { app.smradio.ai.AiSongExplainer({ aiConfig.config.value.profiles }, aiAsk) }
    /** TXT in the notification and a song recorded again: the text to the saved lyrics (D-141, D-154) */
    val lyricsQuickSave by lazy { app.smradio.ai.LyricsQuickSave(lyrics, savedLyrics, songExplainer, songNotes) }
    val songNotes: app.smradio.ai.SongNotesStore by lazy {
        app.smradio.ai.FileSongNotes(java.io.File(context.applicationContext.filesDir, "song-notes.json"))
    }

    /** lives as long as the process: background work that must not depend on a screen */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settingsRepository: SettingsRepository = PersistentSettings(settings, prefs::saveSettings, appScope)
    /** is the app on screen: background work asks it ([BackgroundPolicy]) */
    val visibility = AppVisibility()
    val health = HealthScanner(catalogRepo, catalogRepo.checker, { net.isOnline }, appScope, { proxy.isLocked(it) }, visibility.visible)

    init {
        // saved settings and equalizer are read off the main thread; nothing waits for them
        appScope.launch {
            val saved = prefs.settings.first()
            settings.update { saved }
            val e = prefs.eq.first()
            eq.update(e.enabled, e.gains)
        }
    }

    private val appContext = context.applicationContext

    /** Text block at the top of an exported log: what the app is and in which state it was. */
    fun debugHeader(): String {
        val s = settings.state.value
        val c = catalogRepo.full
        return buildString {
            appendLine("Приложение: $APP_VERSION · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
            appendLine("Сеть: ${net.describe()}")
            appendLine("Настройки: качество=${s.quality} буфер=${s.buffer} ЭЛТ=${s.crt} REC=${if (s.recMode == 1) "непрерывно" else "один трек"} проверка=${s.healthScan} скрывать=${s.hideDead}")
            appendLine(proxy.summary())
            appendLine("Каталог: станций ${c.stations.size}, видимых ${catalogRepo.current.stations.size}, скрыто как недоступные ${catalogRepo.deadCount()}")
            appendLine("Страны (синхронизация): " + catalogRepo.syncInfo.value.entries.joinToString { "${it.key}=${it.value.second}" })
            val h = health.state.value
            append("Проверка станций: ${if (h.running) "идёт ${h.done}/${h.total}" else "не идёт"}, недоступно ${h.dead}")
        }
    }

    companion object {
        const val USER_AGENT = "SantaMonicaRadio/0.1"
    }
}

class App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        DebugLog.init(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            DebugLog.e("CRASH", "необработанное исключение в потоке ${t.name}\n" + android.util.Log.getStackTraceString(e).take(2500))
            val header = try { if (::container.isInitialized) container.debugHeader() else "" } catch (_: Throwable) { "" }
            app.smradio.debug.CrashReports.saveJava(this, t, e, header)
            DebugLog.flush()
            previous?.uncaughtException(t, e)
        }
        container = AppContainer(this)
        logPreviousExits()
        watchNetwork()
        container.schedule.armAll() // restore alarms of scheduled recordings
        keepBackgroundSongsAlive()
        // who uses the CPU while folded away (D-129): the log names the thread before Android closes the app
        app.smradio.debug.CpuWatchdog(container.appScope, container.visibility.visible).start()
    }

    /**
     * Android remembers why our previous processes ended (Java crash, native crash, ANR, killed for memory...). Writing
     * it into the log explains a "the app just closed" even when the app itself had no chance to write anything.
     */
    private fun logPreviousExits() {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        try {
            val prefs = getSharedPreferences("exit-log", MODE_PRIVATE)
            val seen = prefs.getLong("seen", 0L)
            val am = getSystemService(android.app.ActivityManager::class.java)
            val list = am.getHistoricalProcessExitReasons(packageName, 0, 8).filter { it.timestamp > seen }.sortedBy { it.timestamp }
            var report: Pair<String, String>? = null
            val fmt = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US)
            for (x in list) {
                val name = when (x.reason) {
                    android.app.ApplicationExitInfo.REASON_CRASH -> "CRASH (Java)"
                    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                    android.app.ApplicationExitInfo.REASON_ANR -> "ANR (приложение зависло)"
                    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (убито из-за нехватки памяти)"
                    android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                    android.app.ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED (убито сигналом)"
                    android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED (закрыто пользователем)"
                    android.app.ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
                    android.app.ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
                    android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
                    android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
                    android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
                    else -> "код ${x.reason}"
                }
                val bad = x.reason in listOf(
                    android.app.ApplicationExitInfo.REASON_CRASH, android.app.ApplicationExitInfo.REASON_CRASH_NATIVE,
                    android.app.ApplicationExitInfo.REASON_ANR, android.app.ApplicationExitInfo.REASON_LOW_MEMORY,
                    android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, android.app.ApplicationExitInfo.REASON_SIGNALED,
                    android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                )
                val msg = "Exit: прошлый процесс завершён ${fmt.format(java.util.Date(x.timestamp))} · $name · статус ${x.status} · ${x.description ?: "—"} · память ${x.rss / 1024} МБ · важность ${x.importance}"
                if (bad) DebugLog.e("Exit", msg.removePrefix("Exit: ")) else DebugLog.i("Exit", msg.removePrefix("Exit: "))
                val offer = x.reason in listOf(
                    android.app.ApplicationExitInfo.REASON_CRASH, android.app.ApplicationExitInfo.REASON_CRASH_NATIVE,
                    android.app.ApplicationExitInfo.REASON_ANR, android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                )
                if (offer) report = "Прошлый запуск закончился аварийно: $name · ${fmt.format(java.util.Date(x.timestamp))} · ${x.description ?: "—"}" to ""
                if (x.reason == android.app.ApplicationExitInfo.REASON_ANR || x.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    try {
                        x.traceInputStream?.use { st ->
                            val raw = st.readBytes().take(60_000).toByteArray()
                            // text for ANR, protobuf for a native crash: keep the readable runs (signal, library, function names)
                            val runs = Regex("[\\x20-\\x7E]{8,}").findAll(String(raw, Charsets.ISO_8859_1)).map { it.value }.toList()
                            val trace = runs.joinToString(" | ").take(2500)
                            DebugLog.e("Exit", "след: $trace")
                            report = report?.copy(second = trace)
                        }
                    } catch (_: Throwable) { }
                }
            }
            report?.let { app.smradio.debug.CrashReports.saveFromExit(this, it.first, it.second) }
            if (list.isNotEmpty()) prefs.edit { putLong("seen", list.maxOf { it.timestamp }) }
        } catch (t: Throwable) {
            DebugLog.e("Exit", "не удалось прочитать причины завершения процесса", t)
        }
    }

    /** A song finished in the background gets a foreground service, so the process is not killed mid-song (4б.8). */
    private fun keepBackgroundSongsAlive() {
        container.appScope.launch {
            container.recorder.state.map { it.background }.distinctUntilChanged().collect { b ->
                val running = BackgroundRecordingService.running
                if (RecKeepAlive.next(b, running, shown = null) == RecKeepAlive.Action.START) {
                    BackgroundRecordingService.start(this@App)
                }
            }
        }
    }

    /** Logs every change of the default network: type, validation, speed estimates. */
    private fun watchNetwork() {
        try {
            val cm = getSystemService(android.net.ConnectivityManager::class.java)
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) = DebugLog.i("Net", "сеть доступна: ${container.net.describe()}")
                override fun onLost(network: android.net.Network) = DebugLog.w("Net", "сеть потеряна")
                // the system calls back every few seconds as its speed guess moves: log only real changes
                private val filter = app.smradio.playback.NetLogFilter()
                override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                    val d = container.net.describe()
                    if (filter.shouldLog(d)) DebugLog.i("Net", "параметры сети: $d")
                }
            })
        } catch (t: Throwable) {
            DebugLog.e("Net", "не удалось следить за сетью", t)
        }
    }
}
