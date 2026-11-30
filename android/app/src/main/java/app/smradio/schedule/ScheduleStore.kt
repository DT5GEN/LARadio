package app.smradio.schedule

import android.content.Context
import android.util.Log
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
        Scheduler.arm(context, plan)
    }

    @Synchronized
    override fun remove(id: String) {
        Scheduler.cancel(context, id)
        save(_items.value.filter { it.id != id })
    }

    @Synchronized
    override fun setEnabled(id: String, enabled: Boolean) {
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
