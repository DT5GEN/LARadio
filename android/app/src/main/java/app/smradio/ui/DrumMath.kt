package app.smradio.ui

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/** How one row of a drum looks at [DrumMath.look]: smaller, tilted away and fading as it turns from the window. */
data class DrumLook(val scale: Float, val alpha: Float, val rotationX: Float)

/**
 * The drums of the start-time picker (D-152): numbers printed round a horizontal axle, like a mechanical counter.
 * The window shows [VISIBLE] rows: the chosen one in the middle, its neighbours tilted and dimmer, the next ones
 * almost gone. Plain arithmetic, no Compose: the picker asks it where a row is and how it looks.
 */
object DrumMath {
    const val VISIBLE = 5
    /** empty rows above the first and below the last value of a drum that does not go round */
    const val PADS = VISIBLE / 2
    /** a drum that goes round (hours, minutes) is this many turns long; it starts in the middle */
    const val LOOPS = 400
    /** how far a row has turned for each row it is away from the window */
    const val DEG_PER_ROW = 32f

    /** [distance]: rows from the middle of the window, negative above; [fade] and [shrink]: how much a row loses for each of them. */
    fun look(distance: Float, fade: Float = 0.55f, shrink: Float = 0.16f): DrumLook {
        val d = abs(distance)
        return DrumLook(
            scale = 1f - shrink * minOf(d, 2f),
            alpha = (1f - fade * d).coerceIn(0f, 1f),
            // the top of the drum turns away from the viewer, the bottom towards the floor
            rotationX = -(distance * DEG_PER_ROW).coerceIn(-85f, 85f),
        )
    }

    /** The list row in the middle of the window, from the first visible row and how far it has scrolled up. */
    fun centeredRow(firstIndex: Int, firstOffsetPx: Int, rowPx: Int): Int =
        firstIndex + PADS + if (rowPx > 0 && firstOffsetPx * 2 >= rowPx) 1 else 0

    fun valueOf(row: Int, count: Int, wraps: Boolean): Int =
        if (wraps) Math.floorMod(row, count) else (row - PADS).coerceIn(0, count - 1)

    /** The first visible row that puts [value] in the middle of the window. */
    fun firstFor(value: Int, count: Int, wraps: Boolean): Int =
        if (wraps) count * (LOOPS / 2) + value - PADS else value

    /** Rows in the list: a drum that goes round repeats its values, one that does not has empty rows at both ends. */
    fun rows(count: Int, wraps: Boolean): Int = if (wraps) count * LOOPS else count + 2 * PADS
}

/** When a drum clicks: at every row a finger or its fling brings by, but not so often that the clicks run together. */
class DrumTicks(private val gapMs: Long = 30) {
    private var row: Int? = null
    private var last: Long? = null

    /** [row] has come to the middle; the first one is where the drum was opened. */
    fun pass(row: Int, byFinger: Boolean, now: Long): Boolean {
        val moved = this.row.let { it != null && it != row }
        this.row = row
        if (!moved || !byFinger || last.let { it != null && now - it < gapMs }) return false
        last = now
        return true
    }
}

/** The start of a scheduled recording from the three drums: the day, the hour, the minute (local time). */
object StartTime {
    /** Midnight of the day of [ms]. */
    fun dayOf(ms: Long, zone: TimeZone = TimeZone.getDefault()): Long = Calendar.getInstance(zone).apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** The midnights of [count] days from the day of [fromMs]. */
    fun days(fromMs: Long, count: Int, zone: TimeZone = TimeZone.getDefault()): List<Long> {
        val c = Calendar.getInstance(zone).apply { timeInMillis = dayOf(fromMs, zone) }
        return List(count) { i -> if (i > 0) c.add(Calendar.DAY_OF_MONTH, 1); c.timeInMillis }
    }

    fun combine(dayMs: Long, hour: Int, minute: Int, zone: TimeZone = TimeZone.getDefault()): Long = Calendar.getInstance(zone).apply {
        timeInMillis = dayMs
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
