package app.smradio.data

import app.smradio.text.UiText
import app.smradio.R
import android.content.Context
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import app.smradio.BackgroundPolicy

/** Result of the last connection checks of one station. [fails] = consecutive failed checks. */
@Serializable
data class Health(val fails: Int = 0, val checkedAt: Long = 0L, val note: String = "") {
    val dead: Boolean get() = fails >= DEAD_AFTER
    companion object { const val DEAD_AFTER = 2 }
}

class HealthStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = MapSerializer(String.serializer(), Health.serializer())
    private val file = File(context.filesDir, "station-health.json")

    fun load(): Map<String, Health> = try {
        if (file.exists()) json.decodeFromString(ser, file.readText()) else emptyMap()
    } catch (_: Throwable) {
        emptyMap()
    }

    fun save(m: Map<String, Health>) {
        try {
            file.writeTextAtomically(json.encodeToString(ser, m))
        } catch (t: Throwable) {
            DebugLog.w("Health", "результаты проверки не сохранились: ${t.message}")
        }
    }
}

data class ScanState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val dead: Int = 0,
    val current: String = "",
    val finishedAt: Long = 0L,
    val note: UiText? = null,
)

/**
 * Background availability scanner: connects to each station of the chosen countries (not to listen, only to see that a
 * stream opens and gives audio), one station every [INTERVAL_MS], and tells the catalog which ones do not work now.
 * Runs next to playback, moves little traffic (a few KB per station).
 */
class HealthScanner(
    private val repo: CatalogRepository,
    private val checker: StreamChecker,
    private val isOnline: () -> Boolean,
    private val scope: CoroutineScope,
    /** stations of locked countries go only through the VPN: a failure there says nothing about the station itself */
    private val isLocked: (String) -> Boolean = { false },
    /** the app is on screen: the check pauses while it is folded away ([BackgroundPolicy]) */
    private val visible: kotlinx.coroutines.flow.StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(true),
) : StationScan {
    private val _state = MutableStateFlow(ScanState())
    override val state: StateFlow<ScanState> = _state
    private var job: Job? = null

    override val running: Boolean get() = job?.isActive == true

    override fun stop() {
        job?.cancel()
        job = null
        _state.value = _state.value.copy(running = false, current = "")
        DebugLog.i("Health", "проверка станций остановлена")
    }

    /** [regions] = country tabs that matter; [force] re-checks everything, not only what is older than 12 hours. */
    override fun start(regions: Set<String>, force: Boolean) {
        if (running) return
        job = scope.launch {
            try {
                run(regions, force)
            } finally {
                _state.value = _state.value.copy(running = false, current = "")
            }
        }
    }

    private suspend fun run(regions: Set<String>, force: Boolean) {
        val now = System.currentTimeMillis()
        // everything we have, but the countries from the main-screen tabs go first, then the other loaded countries
        val all = repo.full.stations.filter { it.playable }
        val queue = all
            .filter { force || now - (repo.healthOf(it.id)?.checkedAt ?: 0L) > RECHECK_MS }
            .sortedWith(compareBy({ if (it.region in regions) 0 else 1 }, { repo.healthOf(it.id)?.checkedAt ?: 0L }))
        val first = queue.count { it.region in regions }
        if (queue.isEmpty()) {
            _state.value = ScanState(false, 0, 0, repo.deadCount(), finishedAt = now, note = UiText.res(R.string.scan_recent))
            return
        }
        DebugLog.i("Health", "старт проверки: ${queue.size} станций из ${all.size}; сначала вкладки (${regions.joinToString()}): $first, потом остальные страны: ${queue.size - first}")
        _state.value = ScanState(true, 0, queue.size, repo.deadCount())
        var failStreak = 0
        var done = 0
        for (st in queue) {
            if (!scope.isActive) return
            if (!BackgroundPolicy.healthScan(visible.value)) {
                DebugLog.i("Health", "пауза: приложение свёрнуто (проверено $done из ${queue.size})")
                _state.value = _state.value.copy(note = UiText.res(R.string.scan_paused))
                visible.first { it }
                DebugLog.i("Health", "продолжаю проверку")
            }
            while (!isOnline()) {
                _state.value = _state.value.copy(note = UiText.res(R.string.scan_waits))
                delay(10_000)
            }
            _state.value = _state.value.copy(current = st.name, note = null)
            val url = st.streams.firstOrNull()?.url ?: continue
            val t0 = System.currentTimeMillis()
            var verdict: Health? = null
            try {
                checker.check(url)
                verdict = Health(0, System.currentTimeMillis(), "ok")
                failStreak = 0
                DebugLog.i("Health", "✓ ${st.name} (${System.currentTimeMillis() - t0} мс)")
            } catch (e: IOException) {
                val msg = e.message ?: "ошибка"
                val lockedHost = try { isLocked(java.net.URI(url).host ?: "") } catch (_: Throwable) { false }
                if (blocked(msg) || lockedHost) {
                    // the server refuses an anonymous check (geo / token): unknown, not dead
                    verdict = Health(0, System.currentTimeMillis(), "не проверено: $msg")
                    DebugLog.w("Health", "? ${st.name}: $msg")
                } else {
                    failStreak++
                    if (failStreak >= 5 && !internetReachable()) {
                        DebugLog.e("Health", "похоже, нет интернета — проверка прервана, результаты последних станций не учтены")
                        _state.value = _state.value.copy(note = UiText.res(R.string.scan_broken_off))
                        return
                    }
                    val prev = repo.healthOf(st.id)?.fails ?: 0
                    verdict = Health(prev + 1, System.currentTimeMillis(), msg)
                    DebugLog.w("Health", "✗ ${st.name}: $msg (подряд ${prev + 1})")
                }
            }
            verdict?.let { repo.setHealth(st.id, it) }
            done++
            _state.value = _state.value.copy(done = done, dead = repo.deadCount())
            delay(INTERVAL_MS)
        }
        repo.flushHealth()
        _state.value = ScanState(false, done, queue.size, repo.deadCount(), finishedAt = System.currentTimeMillis(), note = UiText.res(R.string.scan_ready))
        DebugLog.i("Health", "проверка закончена: проверено $done, недоступно сейчас ${repo.deadCount()}")
    }

    private fun blocked(msg: String) = msg.contains("HTTP 401") || msg.contains("HTTP 403") || msg.contains("HTTP 451") || msg.contains("HTTP 429")

    private suspend fun internetReachable(): Boolean = try {
        checker.ping()
    } catch (_: Throwable) {
        false
    }

    companion object {
        const val INTERVAL_MS = 5_000L
        const val RECHECK_MS = 12 * 3_600_000L
    }
}
