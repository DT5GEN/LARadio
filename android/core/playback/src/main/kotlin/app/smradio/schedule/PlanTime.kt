package app.smradio.schedule

/** How long until a planned recording starts (D-135): shown as "через 1 ч 20 мин" next to the plan. Plain Kotlin. */
object PlanTime {
    data class Until(val hours: Long, val minutes: Long)

    /** null when the start has come; under a minute counts as one minute */
    fun until(now: Long, start: Long): Until? {
        if (start <= now) return null
        val totalMin = ((start - now) + 59_999) / 60_000
        return Until(totalMin / 60, totalMin % 60)
    }
}
