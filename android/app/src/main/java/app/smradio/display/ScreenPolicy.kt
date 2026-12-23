package app.smradio.display

/**
 * When the screen stays on and when it gets brighter (D-125). Plain Kotlin; RadioActivity feeds it every few
 * seconds and applies the answer to its window.
 *  - playing on the charger: the screen never goes dark;
 *  - playing in landscape (a radio on the table): it stays on for [landscapeIdleMs] after the last touch;
 *  - otherwise the system's own timeout.
 * Extra brightness (experimental, hidden menu) only while it stays on for the charger, and only in the daytime:
 * at night the system's (usually automatic) brightness stays, so the room is not lit up.
 */
class ScreenPolicy(private val landscapeIdleMs: Long = 20 * 60_000L) {
    data class State(
        val playing: Boolean,
        val charging: Boolean,
        val landscape: Boolean,
        /** time since the last touch of the screen */
        val idleMs: Long,
        /** local hour 0..23 */
        val hour: Int,
        /** "brighter on the charger" is on in the hidden menu */
        val boost: Boolean,
    )

    /** [brightness]: 0..1 for the window, null = the system's. */
    data class Decision(val keepOn: Boolean, val brightness: Float?, val reason: String)

    private var last: Decision? = null

    fun decide(s: State): Decision {
        val onCharger = s.playing && s.charging
        val onTable = s.playing && s.landscape && s.idleMs < landscapeIdleMs
        val day = s.hour in DAY_FROM until DAY_UNTIL
        return Decision(
            keepOn = onCharger || onTable,
            brightness = if (onCharger && s.boost && day) DAY_BRIGHTNESS else null,
            reason = when {
                onCharger -> "зарядка"
                onTable -> "альбомная, ${s.idleMs / 60_000} мин без касаний"
                else -> "система"
            },
        )
    }

    /** true when [d] differs from the previous decision (by what it does, not by its reason): log once. */
    fun changed(d: Decision): Boolean {
        val prev = last
        last = d
        return prev == null || prev.keepOn != d.keepOn || prev.brightness != d.brightness
    }

    companion object {
        const val DAY_BRIGHTNESS = 0.8f
        const val DAY_FROM = 7
        const val DAY_UNTIL = 22
    }
}
