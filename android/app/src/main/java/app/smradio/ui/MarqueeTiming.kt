package app.smradio.ui

import kotlin.math.roundToLong

/** Timing of [MarqueeText]: read slowly to the end, glide back four times faster, rest at the start. */
object MarqueeTiming {
    const val SPEED_DP_PER_SEC = 30
    const val START_PAUSE_MS = 3_500L
    const val END_PAUSE_MS = 1_500L
    const val BACK_SPEEDUP = 4
    const val MIN_FORWARD_MS = 600L
    const val MIN_BACK_MS = 250L

    fun forwardMs(overflowPx: Float, pxPerSec: Float): Long =
        (overflowPx / pxPerSec * 1000).roundToLong().coerceAtLeast(MIN_FORWARD_MS)

    fun backMs(forwardMs: Long): Long = (forwardMs / BACK_SPEEDUP).coerceAtLeast(MIN_BACK_MS)
}
