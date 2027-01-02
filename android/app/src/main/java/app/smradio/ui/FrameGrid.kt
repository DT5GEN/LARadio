package app.smradio.ui

import android.os.SystemClock
import kotlinx.coroutines.delay

/**
 * What moves by itself a few times a second (the bars, the old screen, the word that breathes) moves at common moments:
 * the phone then draws one frame for all of them, not one for each.
 */
internal object FrameGrid {
    const val MS = 22L

    /** Sleeps until the next moment of those that come every [everyMs]. */
    suspend fun rest(everyMs: Long) = delay(untilNext(SystemClock.uptimeMillis(), everyMs))

    fun untilNext(nowMs: Long, everyMs: Long): Long = everyMs - nowMs % everyMs
}
