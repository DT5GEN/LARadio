package app.smradio.debug

import android.system.Os
import android.system.OsConstants
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * While the app is folded away, once a minute: how much CPU each thread used ([ThreadCpu]). A minute above 1 % of a
 * core goes to the log (tag `Cpu`) with the five busiest threads, so the next "excessive CPU" close shows its culprit
 * (D-129). Reading ~100 small files a minute costs next to nothing; on screen it does not run.
 */
class CpuWatchdog(private val scope: CoroutineScope, private val visible: StateFlow<Boolean>) {
    private val ticksPerSecond: Long = try { Os.sysconf(OsConstants._SC_CLK_TCK).takeIf { it > 0 } ?: 100L } catch (_: Throwable) { 100L }

    fun start() {
        scope.launch(Dispatchers.IO) {
            var prev: List<ThreadCpu.Sample>? = null
            while (isActive) {
                delay(PERIOD_MS)
                if (visible.value) { prev = null; continue }
                val now = read()
                prev?.let { p ->
                    val total = ThreadCpu.total(p, now)
                    if (ThreadCpu.heavy(total, ticksPerSecond, PERIOD_MS)) {
                        val top = ThreadCpu.top(p, now).joinToString(", ") { (name, t) -> "$name ${sec(t)}" }
                        DebugLog.w("Cpu", "в фоне за минуту ${sec(total)} с процессора: $top")
                    }
                }
                prev = now
            }
        }
    }

    private fun sec(ticks: Long) = "%.1f".format(ticks.toDouble() / ticksPerSecond)

    private fun read(): List<ThreadCpu.Sample> =
        File("/proc/self/task").listFiles().orEmpty().mapNotNull { dir ->
            try { ThreadCpu.parse(File(dir, "stat").readText()) } catch (_: Exception) { null }
        }

    companion object {
        const val PERIOD_MS = 60_000L
    }
}
