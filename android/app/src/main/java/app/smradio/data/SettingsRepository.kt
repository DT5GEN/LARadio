package app.smradio.data

import app.smradio.debug.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** User settings as the screens and the player see them. Tests use an in-memory fake. */
interface SettingsRepository {
    val settings: StateFlow<Settings>
    fun update(block: (Settings) -> Settings)
}

/** Sleep timer as the screens see it ([SleepTimer] in the app). */
interface SleepControl {
    /** end time (epoch ms), null = off */
    val endAtMs: StateFlow<Long?>
    fun start(minutes: Int)
    fun cancel()
}

/** In-memory state shared with the playback service, every change written to DataStore in the background. */
class PersistentSettings(
    private val controller: SettingsController,
    private val save: suspend (Settings) -> Unit,
    private val scope: CoroutineScope,
) : SettingsRepository {
    override val settings: StateFlow<Settings> get() = controller.state

    override fun update(block: (Settings) -> Settings) {
        controller.update(block)
        val s = controller.state.value
        DebugLog.i("Settings", s.toString())
        scope.launch { save(s) }
    }
}
