package app.smradio

import android.content.res.Configuration
import app.smradio.text.LanguageChoice
import app.smradio.text.Language
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import android.util.Log
import app.smradio.alarm.AlarmStore
import app.smradio.alarm.RingMark
import app.smradio.copy.SettingsCopies
import app.smradio.debug.CpuWatchdog
import app.smradio.debug.CrashReports
import app.smradio.debug.DebugLog
import app.smradio.debug.PreviousExits
import app.smradio.display.LauncherIcon
import app.smradio.lyrics.Net
import app.smradio.lyrics.RecLyricsKeeper
import app.smradio.playback.NetworkLog
import app.smradio.playback.rec.BackgroundRecordingService
import app.smradio.playback.rec.RecKeepAlive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class App : Application() {
    /** Not to be asked for before the phone is unlocked for the first time since its start: nothing of it can be read then. */
    private val built = lazy { AppContainer(this) }
    val container: AppContainer by built

    /** the alarms can be read also on a phone that is still locked after its start */
    val alarms by lazy { AlarmStore(this) }
    val unlocked: Boolean get() = getSystemService(UserManager::class.java).isUserUnlocked
    /** is a screen of the app on now */
    val seen: Boolean get() = built.isInitialized() && container.visibility.visible.value

    /** the copy of the settings in a file of the listener's */
    val copies by lazy { SettingsCopies(this, { alarms }, { language }) }

    /** the language of the interface; readable on a locked phone too */
    val language by lazy { LanguageChoice(this) }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        language.changed()
    }

    override fun onCreate() {
        super.onCreate()
        reportCrashes()
        // the settings of a copy take the place of these before anything has read them
        if (unlocked) copies.applyPending()
        language.start(unlocked)
        Language.heard(this)
        if (unlocked) start() else {
            DebugLog.i("App", "телефон ещё не разблокирован: работает только будильник")
            registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { unregisterReceiver(this); copies.applyPending(); language.start(true); start() }
            }, IntentFilter(Intent.ACTION_USER_UNLOCKED))
        }
        alarms.restore("запуск приложения")
        RingMark(this).resume(this)
    }

    private fun start() {
        DebugLog.init(this)
        PreviousExits(this).log()
        NetworkLog(this, container.network.monitor).start()
        container.recording.schedule.armAll() // restore alarms of scheduled recordings
        keepBackgroundSongsAlive()
        keepRecordedTexts()
        container.appScope.launch { LauncherIcon(this@App).followScreen(container.visibility.visible) }
        // is a newer version out: once a day, and only while somebody looks
        container.appScope.launch { container.visibility.visible.collectLatest { on -> while (on) { container.updates.lookIfDue(); delay(3_600_000) } } }
        // who uses the CPU while folded away (D-129): the log names the thread before Android closes the app
        CpuWatchdog(container.appScope, container.visibility.visible).start()
    }

    /** A crash is written down before the process dies; the next start offers to send it. */
    private fun reportCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            DebugLog.e("CRASH", "необработанное исключение в потоке ${t.name}\n" + Log.getStackTraceString(e).take(2500))
            val header = try { if (built.isInitialized()) container.debugHeader() else "" } catch (_: Throwable) { "" }
            CrashReports.saveJava(this, t, e, header)
            DebugLog.flush()
            // the ring goes on without waiting for the system to start the app anew
            runCatching { RingMark(this).goOn(this) }
            previous?.uncaughtException(t, e)
        }
    }

    /** The text of a recorded song is kept with the recording. */
    private fun keepRecordedTexts() {
        val monitor = container.network.monitor
        RecLyricsKeeper(
            container.songs.recordedTexts, container.recording.store.items, container.visibility.visible,
            { visible -> Net(monitor.isOnline, monitor.isUnmetered, visible) }, container.appScope,
        ).start()
    }

    /** A song finished in the background gets a foreground service, so the process is not killed mid-song (4б.8). */
    private fun keepBackgroundSongsAlive() {
        container.appScope.launch {
            container.recording.recorder.state.map { it.background }.distinctUntilChanged().collect { b ->
                val running = BackgroundRecordingService.running
                if (RecKeepAlive.next(b, running, shown = null) == RecKeepAlive.Action.START) {
                    BackgroundRecordingService.start(this@App)
                }
            }
        }
    }
}
