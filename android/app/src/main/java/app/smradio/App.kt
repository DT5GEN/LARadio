package app.smradio

import android.app.Application
import android.util.Log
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        DebugLog.init(this)
        reportCrashes()
        container = AppContainer(this)
        PreviousExits(this).log()
        NetworkLog(this, container.network.monitor).start()
        container.recording.schedule.armAll() // restore alarms of scheduled recordings
        keepBackgroundSongsAlive()
        keepRecordedTexts()
        container.appScope.launch { LauncherIcon(this@App).followScreen(container.visibility.visible) }
        // who uses the CPU while folded away (D-129): the log names the thread before Android closes the app
        CpuWatchdog(container.appScope, container.visibility.visible).start()
    }

    /** A crash is written down before the process dies; the next start offers to send it. */
    private fun reportCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            DebugLog.e("CRASH", "необработанное исключение в потоке ${t.name}\n" + Log.getStackTraceString(e).take(2500))
            val header = try { if (::container.isInitialized) container.debugHeader() else "" } catch (_: Throwable) { "" }
            CrashReports.saveJava(this, t, e, header)
            DebugLog.flush()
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
