package app.smradio.alarm

/** The volume of the alarms in the phone, [now] of [max] steps. */
data class AlarmVolume(val now: Int, val max: Int) {
    /** so quiet that it may not wake: the listener is told */
    val low: Boolean get() = now * 4 < max
    /** what it is raised to when the listener presses for it */
    val better: Int get() = (max * 2 + 2) / 3
}
