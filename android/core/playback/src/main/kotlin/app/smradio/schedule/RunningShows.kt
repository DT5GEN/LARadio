package app.smradio.schedule

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A scheduled recording that runs now: [bytes] written so far. */
data class RunningShow(val planId: String, val stationName: String, val startMs: Long, val endMs: Long, val bytes: Long = 0)

/**
 * The scheduled recordings running right now (D-135): the recording service reports, the screens show it. Before,
 * only the notification knew. Thread-safe (the service writes from its own threads).
 */
class RunningShows {
    private val _running = MutableStateFlow<List<RunningShow>>(emptyList())
    val running: StateFlow<List<RunningShow>> = _running.asStateFlow()

    @Synchronized fun started(planId: String, stationName: String, startMs: Long, endMs: Long) {
        _running.value = _running.value.filterNot { it.planId == planId } + RunningShow(planId, stationName, startMs, endMs)
    }

    @Synchronized fun progress(planId: String, bytes: Long) {
        _running.value = _running.value.map { if (it.planId == planId) it.copy(bytes = bytes) else it }
    }

    @Synchronized fun finished(planId: String) {
        _running.value = _running.value.filterNot { it.planId == planId }
    }
}
