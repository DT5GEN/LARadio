package app.smradio.schedule

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar

object Repeat {
    const val NONE = "none"
    const val DAILY = "daily"
    const val WEEKDAYS = "weekdays"
    const val WEEKLY = "weekly"
}

/** "Record station X at time T for N minutes" (docs/CONCEPT.md 5.9b). */
@Serializable
data class RecPlan(
    val id: String,
    val stationId: String,
    val stationName: String,
    val genres: List<String> = emptyList(),
    /** first start; for repeating plans only the time of day (and, for weekly, the weekday) matters afterwards */
    val startMs: Long,
    val durationMin: Int,
    val repeat: String = Repeat.NONE,
    val enabled: Boolean = true,
)

/** Start of the earliest occurrence that has not finished yet at [after] (it may already be running), or null. */
fun RecPlan.nextStart(after: Long): Long? {
    val durMs = durationMin * 60_000L
    if (repeat == Repeat.NONE) return startMs.takeIf { it + durMs > after }
    val base = Calendar.getInstance().apply { timeInMillis = startMs }
    val hour = base.get(Calendar.HOUR_OF_DAY)
    val minute = base.get(Calendar.MINUTE)
    val startDow = base.get(Calendar.DAY_OF_WEEK)
    val day = Calendar.getInstance().apply {
        timeInMillis = maxOf(startMs, after - durMs)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -1)
    }
    for (i in 0 until 10) {
        val cand = (day.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dow = day.get(Calendar.DAY_OF_WEEK)
        val dayOk = when (repeat) {
            Repeat.WEEKDAYS -> dow in Calendar.MONDAY..Calendar.FRIDAY
            Repeat.WEEKLY -> dow == startDow
            else -> true
        }
        if (dayOk && cand >= startMs && cand + durMs > after) return cand
        day.add(Calendar.DAY_OF_YEAR, 1)
    }
    return null
}

/** Persistent list of plans (filesDir/plans.json); every change re-arms the system alarms. */
class ScheduleStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(RecPlan.serializer())
    private val file = File(context.filesDir, "plans.json")
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<RecPlan>> get() = _items

    private fun load(): List<RecPlan> = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyList()
    } catch (t: Throwable) {
        Log.w(TAG, "load failed", t)
        emptyList()
    }

    @Synchronized
    private fun save(list: List<RecPlan>) {
        _items.value = list
        try { file.writeText(json.encodeToString(serializer, list)) } catch (t: Throwable) { Log.w(TAG, "save failed", t) }
    }

    @Synchronized
    fun add(plan: RecPlan) {
        save(_items.value + plan)
        Scheduler.arm(context, plan)
    }

    @Synchronized
    fun remove(id: String) {
        Scheduler.cancel(context, id)
        save(_items.value.filter { it.id != id })
    }

    @Synchronized
    fun setEnabled(id: String, enabled: Boolean) {
        val plan = _items.value.find { it.id == id }?.copy(enabled = enabled) ?: return
        save(_items.value.map { if (it.id == id) plan else it })
        if (enabled) Scheduler.arm(context, plan) else Scheduler.cancel(context, id)
    }

    /** App start / device boot: restore alarms; forget one-time plans that are already over. */
    @Synchronized
    fun armAll() {
        val now = System.currentTimeMillis()
        val alive = _items.value.filter { it.repeat != Repeat.NONE || it.nextStart(now) != null }
        if (alive.size != _items.value.size) save(alive)
        alive.forEach { Scheduler.arm(context, it, now) }
    }

    private companion object { const val TAG = "ScheduleStore" }
}
