package app.smradio

import android.app.Application
import android.content.Context
import app.smradio.data.CatalogRepository
import app.smradio.data.Prefs
import app.smradio.data.SettingsController
import app.smradio.data.SleepTimer
import app.smradio.playback.NetworkMonitor
import app.smradio.playback.rec.RecPlayer
import app.smradio.schedule.ScheduleStore
import app.smradio.playback.rec.RecordingStore
import app.smradio.playback.rec.TrackRecorder
import app.smradio.playback.dsp.EqController
import app.smradio.data.HealthScanner
import app.smradio.debug.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Manual dependency container (the project is small, no DI framework needed). */
class AppContainer(context: Context) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .dns(app.smradio.data.FallbackDns(OkHttpClient()))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    val catalogRepo = CatalogRepository(context.applicationContext, http)
    val prefs = Prefs(context.applicationContext)
    val eq = EqController().also { controller ->
        // tiny DataStore read, needed so the first audio buffer already uses the saved equalizer
        val saved = runBlocking { prefs.eq.first() }
        controller.update(saved.enabled, saved.gains)
    }
    val settings = SettingsController(runBlocking { prefs.settings.first() })
    val sleep = SleepTimer()
    val net = NetworkMonitor(context.applicationContext)
    val recordings = RecordingStore(context.applicationContext)
    val recorder = TrackRecorder(context.applicationContext, recordings)
    val recPlayer = RecPlayer(context.applicationContext)
    val schedule = ScheduleStore(context.applicationContext)

    /** lives as long as the process: background work that must not depend on a screen */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val health = HealthScanner(catalogRepo, catalogRepo.checker, { net.isOnline }, appScope)

    private val appContext = context.applicationContext

    /** Text block at the top of an exported log: what the app is and in which state it was. */
    fun debugHeader(): String {
        val v = try {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).let { "${it.versionName} (${it.longVersionCode})" }
        } catch (_: Throwable) { "?" }
        val s = settings.state.value
        val c = catalogRepo.full
        return buildString {
            appendLine("Приложение: v$v · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
            appendLine("Сеть: ${net.describe()}")
            appendLine("Настройки: качество=${s.quality} буфер=${s.buffer} ЭЛТ=${s.crt} REC=${if (s.recMode == 1) "непрерывно" else "один трек"} проверка=${s.healthScan} скрывать=${s.hideDead}")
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
            DebugLog.flush()
            previous?.uncaughtException(t, e)
        }
        container = AppContainer(this)
        watchNetwork()
        container.schedule.armAll() // restore alarms of scheduled recordings
    }

    /** Logs every change of the default network: type, validation, speed estimates. */
    private fun watchNetwork() {
        try {
            val cm = getSystemService(android.net.ConnectivityManager::class.java)
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) = DebugLog.i("Net", "сеть доступна: ${container.net.describe()}")
                override fun onLost(network: android.net.Network) = DebugLog.w("Net", "сеть потеряна")
                override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) =
                    DebugLog.i("Net", "параметры сети: ${container.net.describe()}")
            })
        } catch (t: Throwable) {
            DebugLog.e("Net", "не удалось следить за сетью", t)
        }
    }
}
