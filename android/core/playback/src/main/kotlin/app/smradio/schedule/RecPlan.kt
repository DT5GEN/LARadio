package app.smradio.schedule

import kotlinx.serialization.Serializable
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
