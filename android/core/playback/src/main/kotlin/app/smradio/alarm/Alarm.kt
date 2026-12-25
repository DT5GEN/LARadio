package app.smradio.alarm

import kotlinx.serialization.Serializable
import java.util.Calendar
import java.util.TimeZone

/** The alarm clock. There is one in the app for now, the file keeps a list. */
@Serializable
data class Alarm(
    val id: String = "alarm",
    val hour: Int = 7,
    val minute: Int = 30,
    /** 1 is Monday, 7 is Sunday; none: it rings once */
    val days: Set<Int> = emptySet(),
    val stationId: String? = null,
    val stationName: String = "",
    /** the addresses of the station, the best one first: before the phone is unlocked the catalog cannot be read */
    val streams: List<String> = emptyList(),
    val tune: Tune = Tune.OWN,
    val instead: Instead = Instead.RECORDINGS,
    /** the sound grows for half a minute */
    val gently: Boolean = true,
    val enabled: Boolean = false,
    /** the moment the system wakes the app at; null: none is set */
    val due: Long? = null,
    /** [due] is ten minutes after a ring, not the time of the alarm */
    val snoozed: Boolean = false,
) {
    enum class Tune { OWN, PHONE }

    /** what plays when the radio does not */
    enum class Instead { RECORDINGS, TUNE }
}

/** When the alarm rings; the wall clock counts, so it is asked again when the clock or the time zone changes. */
object AlarmTime {
    /** a phone switched on later than this after the time says "missed" and does not ring */
    const val LATE_MS = 10 * 60_000L
    const val SNOOZE_MS = 10 * 60_000L

    /** The first time after [after] by the clock of [zone]. */
    fun next(a: Alarm, after: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val c = Calendar.getInstance(zone).apply {
            timeInMillis = after
            set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        while (c.timeInMillis <= after || (a.days.isNotEmpty() && dayOf(c) !in a.days)) {
            c.add(Calendar.DAY_OF_MONTH, 1)
            // an hour that did not exist in the night of the summer time moved the clock: back to the wanted one
            c.set(Calendar.HOUR_OF_DAY, a.hour); c.set(Calendar.MINUTE, a.minute)
        }
        return c.timeInMillis
    }

    private fun dayOf(c: Calendar): Int = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1

    fun enable(a: Alarm, now: Long, zone: TimeZone = TimeZone.getDefault()): Alarm = a.copy(enabled = true, snoozed = false, due = next(a, now, zone))
    fun disable(a: Alarm): Alarm = a.copy(enabled = false, snoozed = false, due = null)

    /** Its time has come or is over: a repeated one goes on to the next day, one for once is off. */
    fun passed(a: Alarm, now: Long, zone: TimeZone = TimeZone.getDefault()): Alarm = if (a.days.isEmpty()) disable(a) else enable(a, now, zone)

    /** "Ten minutes more": also for one that rang for once. */
    fun snooze(a: Alarm, now: Long): Alarm = a.copy(enabled = true, snoozed = true, due = now + SNOOZE_MS)

    /** What to do with an alarm after the phone was off or its clock was changed. */
    sealed interface Check {
        /** the alarm to keep and to set in the system */
        val alarm: Alarm
        data class Wait(override val alarm: Alarm) : Check
        data class RingNow(override val alarm: Alarm) : Check
        data class Missed(override val alarm: Alarm, val at: Long) : Check
    }

    fun check(a: Alarm, now: Long, zone: TimeZone = TimeZone.getDefault()): Check {
        val due = a.due
        return when {
            !a.enabled -> Check.Wait(a)
            due == null -> Check.Wait(enable(a, now, zone))
            due > now -> Check.Wait(if (a.snoozed) a.copy(due = minOf(due, now + SNOOZE_MS)) else enable(a, now, zone))
            now - due <= LATE_MS -> Check.RingNow(a)
            else -> Check.Missed(passed(a, now, zone), due)
        }
    }
}
