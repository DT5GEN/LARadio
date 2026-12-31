package app.smradio.clip

import kotlin.math.abs

/** A rectangle: in the units of the picture, or in parts of a video. */
data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** Where the listener has moved the video in its window: -1..1, 0 is the middle. */
data class Shift(val x: Float = 0f, val y: Float = 0f)

/** The listener's own video in the window of the frame: it fills the window, what does not fit is cut off. */
object VideoFit {
    /** People film upright more often; a square one goes there too. */
    fun lookOf(width: Int, height: Int): ClipLook = if (width > height) ClipLook.WIDE else ClipLook.TALL

    /** The part of a video of [width] by [height] (as it is seen, not as it is stored) that is shown, 0..1. */
    fun part(width: Int, height: Int, window: Area, shift: Shift = Shift()): Area {
        val video = width.coerceAtLeast(1).toFloat() / height.coerceAtLeast(1)
        val hole = window.width / window.height
        val w = if (video > hole) hole / video else 1f
        val h = if (video > hole) 1f else video / hole
        val left = (1 - w) * (shift.x + 1) / 2
        val top = (1 - h) * (shift.y + 1) / 2
        return Area(left, top, left + w, top + h)
    }

    /** The finger has moved by [dx], [dy], in parts of the window: the picture goes with it, never past its edge. */
    fun dragged(from: Shift, dx: Float, dy: Float, width: Int, height: Int, window: Area): Shift {
        val part = part(width, height, window, from)
        fun moved(now: Float, by: Float, size: Float) = if (abs(1 - size) < 0.001f) now else (now - 2 * by * size / (1 - size)).coerceIn(-1f, 1f)
        return Shift(moved(from.x, dx, part.width), moved(from.y, dy, part.height))
    }
}
