package app.smradio.schedule

import android.content.Context
import android.util.Log
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Persistent list of plans (filesDir/plans.json); every change re-arms the system alarms. */
/** Planned recordings as the screens see them ([ScheduleStore] in the app, a fake in tests). */
interface PlanStore {
    val items: StateFlow<List<RecPlan>>
    fun add(plan: RecPlan)
    fun remove(id: String)
    fun setEnabled(id: String, enabled: Boolean)
    /** the same plan (by id) with a new station, time, length or repeat (D-135) */
    fun update(plan: RecPlan)
}

class ScheduleStore(private val context: Context) : PlanStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(RecPlan.serializer())
    private val file = File(context.filesDir, "plans.json")
    private val _items = MutableStateFlow(load())
    override val items: StateFlow<List<RecPlan>> get() = _items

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
    override fun add(plan: RecPlan) {
        save(_items.value + plan)
        DebugLog.i("Schedule", "новая запись: ${describe(plan)}")
        Scheduler.arm(context, plan)
    }

    @Synchronized
    override fun update(plan: RecPlan) {
        if (_items.value.none { it.id == plan.id }) return add(plan)
        save(_items.value.map { if (it.id == plan.id) plan else it })
        DebugLog.i("Schedule", "запись изменена: ${describe(plan)}")
        if (plan.enabled) Scheduler.arm(context, plan) else Scheduler.cancel(context, plan.id)
    }

    @Synchronized
    override fun remove(id: String) {
        Scheduler.cancel(context, id)
        _items.value.find { it.id == id }?.let { DebugLog.i("Schedule", "запись удалена из расписания: ${describe(it)}") }
        save(_items.value.filter { it.id != id })
    }

    @Synchronized
    override fun setEnabled(id: String, enabled: Boolean) {
        val plan = _items.value.find { it.id == id }?.copy(enabled = enabled) ?: return
        save(_items.value.map { if (it.id == id) plan else it })
        if (enabled) Scheduler.arm(context, plan) else Scheduler.cancel(context, id)
    }

    /** Another schedule instead of this one (the settings of a copy); [armAll] sets it. */
    @Synchronized
    fun replace(plans: List<RecPlan>) {
        _items.value.forEach { Scheduler.cancel(context, it.id) }
        file.writeTextAtomically(json.encodeToString(serializer, plans))
        _items.value = plans
        DebugLog.i("Schedule", "расписание из копии: ${plans.size}")
    }

    /** App start / device boot: restore alarms; forget one-time plans that are already over. */
    @Synchronized
    fun armAll() {
        val now = System.currentTimeMillis()
        val alive = _items.value.filter { it.repeat != Repeat.NONE || it.nextStart(now) != null }
        if (alive.size != _items.value.size) save(alive)
        alive.forEach { Scheduler.arm(context, it, now) }
    }

    private companion object {
        const val TAG = "ScheduleStore"

        fun describe(p: RecPlan) = "${p.stationName} · ${java.text.SimpleDateFormat("EEE d MMM HH:mm", java.util.Locale("ru")).format(java.util.Date(p.startMs))} · ${p.durationMin} мин · повтор ${p.repeat}${if (p.enabled) "" else " · выключена"}"
    }
}
