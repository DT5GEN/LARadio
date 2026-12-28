package app.smradio.alarm

import android.content.Context
import app.smradio.debug.DebugLog
import app.smradio.io.writeTextAtomically
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The alarms as the screens see them ([AlarmStore] in the app, a fake in tests). */
interface AlarmBook {
    val items: StateFlow<List<Alarm>>
    /** keeps it, by its id, and sets or cancels it in the system */
    fun save(alarm: Alarm)

    companion object {
        /** "ten minutes more" is an alarm of its own: the one it came from keeps its next day */
        const val AGAIN = "again"
    }
}

/** What the store asks of the system; a fake in tests. */
interface AlarmBell {
    fun arm(alarm: Alarm, at: Long)
    fun cancel(id: String)
    fun missed(alarm: Alarm, at: Long)
}

/**
 * The list of the alarms (alarms.json). It is kept where the app can read it before the phone is unlocked for the first
 * time: a phone that restarted at night is still locked in the morning.
 */
class AlarmStore(dir: File, private val bell: AlarmBell) : AlarmBook {
    constructor(context: Context) : this(context.createDeviceProtectedStorageContext().filesDir, SystemBell(context.applicationContext))

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val serializer = ListSerializer(Alarm.serializer())
    private val file = File(dir, "alarms.json")
    private val _items = MutableStateFlow(load())
    override val items: StateFlow<List<Alarm>> get() = _items

    private fun load(): List<Alarm> = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyList()
    } catch (t: Throwable) {
        DebugLog.e(TAG, "список будильников не прочитан", t)
        emptyList()
    }

    fun find(id: String?): Alarm? = _items.value.find { it.id == id }

    @Synchronized
    override fun save(alarm: Alarm) {
        keep(alarm)
        val at = alarm.due
        if (alarm.enabled && at != null) bell.arm(alarm, at) else bell.cancel(alarm.id)
        DebugLog.i(TAG, if (at == null) "выключен: ${describe(alarm)}" else "поставлен на ${fmt(at)}: ${describe(alarm)}")
    }

    /** Other alarms instead of these (the settings of a copy); [restore] sets them. */
    @Synchronized
    fun replace(alarms: List<Alarm>) {
        _items.value.forEach { bell.cancel(it.id) }
        file.writeTextAtomically(json.encodeToString(serializer, alarms))
        _items.value = alarms
        DebugLog.i(TAG, "будильники из копии: ${alarms.size}")
    }

    private fun keep(alarm: Alarm) {
        val rest = _items.value
        // the one of "ten minutes more" is needed only while it waits
        val list = if (alarm.id == AlarmBook.AGAIN && !alarm.enabled) rest.filter { it.id != alarm.id }
        else if (rest.any { it.id == alarm.id }) rest.map { if (it.id == alarm.id) alarm else it } else rest + alarm
        if (list == rest) return
        _items.value = list
        try { file.writeTextAtomically(json.encodeToString(serializer, list)) } catch (t: Throwable) { DebugLog.e(TAG, "список будильников не записан", t) }
    }

    /** After a start of the phone or the app, an update, a change of the clock or the time zone. */
    @Synchronized
    fun restore(why: String, now: Long = System.currentTimeMillis()) {
        for (a in _items.value.filter { it.enabled }) {
            val check = AlarmTime.check(a, now)
            when (check) {
                is AlarmTime.Check.Wait -> { keep(check.alarm); check.alarm.due?.let { bell.arm(check.alarm, it) } }
                // not from here: Android 15 lets no player start from the start of the phone, but lets it from an alarm
                is AlarmTime.Check.RingNow -> bell.arm(a, now + 2_000)
                is AlarmTime.Check.Missed -> { bell.missed(a, check.at); save(check.alarm) }
            }
            DebugLog.i(TAG, "$why: ${describe(check.alarm)} · " + when (check) {
                is AlarmTime.Check.Wait -> "ждёт ${check.alarm.due?.let(::fmt)}"
                is AlarmTime.Check.RingNow -> "время уже наступило, звонит сейчас"
                is AlarmTime.Check.Missed -> "пропущен ${fmt(check.at)}"
            })
        }
    }

    companion object {
        const val TAG = "Alarm"
        fun fmt(ms: Long): String = SimpleDateFormat("EEE d MMM HH:mm:ss", Locale("ru")).format(Date(ms))
        fun describe(a: Alarm) = "%02d:%02d".format(a.hour, a.minute) + (if (a.id == AlarmBook.AGAIN) " (отложен)" else "") +
            " · дни ${a.days.sorted().joinToString("").ifEmpty { "один раз" }} · ${a.stationName.ifEmpty { "без станции" }} · мелодия ${a.tune} · вместо радио ${a.instead}"
    }
}
