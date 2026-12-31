package app.smradio

import android.content.Context
import android.os.Build
import app.smradio.data.HealthScanner
import app.smradio.data.PersistentSettings
import app.smradio.data.Prefs
import app.smradio.data.Settings
import app.smradio.data.SettingsController
import app.smradio.data.SettingsRepository
import app.smradio.data.SleepTimer
import app.smradio.display.DisplayPrefs
import app.smradio.playback.dsp.EqController
import app.smradio.update.SharedUpdateStore
import app.smradio.update.updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Manual dependency container (the project is small, no DI framework needed). What belongs together is in parts:
 * [network], [songs], [recording], [clip], [header]; here are the settings and what lives as long as the process.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    /** lives as long as the process: background work that must not depend on a screen */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val network = NetworkParts(app)
    val songs = SongParts(app, network)
    val recording = RecordingParts(app, network.http, songs, appScope)
    val clip by lazy { ClipParts(app) }

    val prefs = Prefs(app)
    val displayPrefs = DisplayPrefs(app)
    val header = HeaderParts(app, network, displayPrefs)
    /** Defaults until [appScope] has read the saved values (a few ms after start); observers react to the change. */
    val eq = EqController()
    val settings = SettingsController(Settings())
    val settingsRepository: SettingsRepository = PersistentSettings(settings, prefs::saveSettings, appScope)
    val sleep = SleepTimer()
    /** is the app on screen: background work asks it ([BackgroundPolicy]) */
    val visibility = AppVisibility()
    /** is something heard now; told by the player */
    val sounds = MutableStateFlow(false)
    val updateStore = SharedUpdateStore(app)
    /** updates of the app itself */
    val updates by lazy { updater(app as App, updateStore) }
    val health = HealthScanner(
        network.catalog, network.catalog.checker, { network.monitor.isOnline }, appScope, { network.proxy.isLocked(it) }, visibility.visible,
    )

    init {
        // saved settings and equalizer are read off the main thread; nothing waits for them
        appScope.launch {
            val saved = prefs.settings.first()
            settings.update { saved }
            val e = prefs.eq.first()
            eq.update(e.enabled, e.gains)
        }
    }

    /** Text block at the top of an exported log: what the app is and in which state it was. */
    fun debugHeader(): String {
        val s = settings.state.value
        val c = network.catalog.full
        return buildString {
            appendLine("Приложение: $APP_VERSION · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
            appendLine("Сеть: ${network.monitor.describe()}")
            appendLine("Настройки: качество=${s.quality} буфер=${s.buffer} ЭЛТ=${s.crt} REC=${when (s.recMode) { 1 -> "эфир"; 2 -> "целая песня"; else -> "один трек" }} проверка=${s.healthScan} скрывать=${s.hideDead}")
            appendLine(network.proxy.summary())
            appendLine("Каталог: станций ${c.stations.size}, видимых ${network.catalog.current.stations.size}, скрыто как недоступные ${network.catalog.deadCount()}")
            appendLine("Страны (синхронизация): " + network.catalog.syncInfo.value.entries.joinToString { "${it.key}=${it.value.second}" })
            val h = health.state.value
            append("Проверка станций: ${if (h.running) "идёт ${h.done}/${h.total}" else "не идёт"}, недоступно ${h.dead}")
        }
    }

    companion object {
        const val USER_AGENT = "SantaMonicaRadio/0.1"
    }
}
