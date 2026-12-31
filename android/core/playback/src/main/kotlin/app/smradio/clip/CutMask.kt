package app.smradio.clip

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What of a picture belongs to the car: 0..255 for each point (D-263). */
class CutMask(val width: Int, val height: Int, val points: ByteArray = ByteArray(width * height)) {
    operator fun get(x: Int, y: Int): Int = points[y * width + x].toInt() and 0xFF
    operator fun set(x: Int, y: Int, part: Int) { points[y * width + x] = part.toByte() }
    fun has(x: Int, y: Int): Boolean = x in 0 until width && y in 0 until height && get(x, y) >= HALF

    /** A piece of a picture, its last column and row are not in it. */
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    /** null: it is empty */
    val box: Box? get() {
        var l = width; var t = height; var r = -1; var b = -1
        for (y in 0 until height) for (x in 0 until width) if (get(x, y) >= HALF) { l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y) }
        return if (r < 0) null else Box(l, t, r + 1, b + 1)
    }

    val count: Int get() = points.count { it.toInt() and 0xFF >= HALF }

    /** Its biggest piece alone, without holes: what is seen through the windows goes with the car. */
    fun whole(): CutMask = alone(filled = true)

    /** Its biggest piece alone; a hole the finger has made stays. */
    fun biggest(): CutMask = alone(filled = false)

    private fun alone(filled: Boolean): CutMask {
        val piece = IntArray(width * height)
        var best = 0
        var most = 0
        var n = 0
        for (i in piece.indices) if (piece[i] == 0 && points[i].toInt() and 0xFF >= HALF) {
            val size = flood(piece, i, ++n) { points[it].toInt() and 0xFF >= HALF }
            if (size > most) { most = size; best = n }
        }
        val out = CutMask(width, height)
        if (best == 0) return out
        // what the edge of the picture reaches without the piece is around it, all other is in it
        val around = IntArray(width * height)
        fun from(i: Int) { if (around[i] == 0 && piece[i] != best) flood(around, i, 1) { piece[it] != best } }
        for (x in 0 until width) { from(x); from((height - 1) * width + x) }
        for (y in 0 until height) { from(y * width); from(y * width + width - 1) }
        for (i in piece.indices) {
            out.points[i] = when {
                piece[i] == best -> points[i]
                around[i] == 0 && filled -> -1
                // the soft edge of the piece itself
                touches(piece, best, i) -> points[i]
                else -> 0
            }
        }
        return out
    }

    private fun touches(piece: IntArray, n: Int, i: Int): Boolean {
        val x = i % width
        return x > 0 && piece[i - 1] == n || x < width - 1 && piece[i + 1] == n || i >= width && piece[i - width] == n || i < piece.size - width && piece[i + width] == n
    }

    private inline fun flood(to: IntArray, first: Int, n: Int, belongs: (Int) -> Boolean): Int {
        var stack = IntArray(1024)
        var top = 0
        var size = 0
        stack[top++] = first
        to[first] = n
        while (top > 0) {
            val i = stack[--top]
            size++
            val x = i % width
            for (side in 0..3) {
                val j = when (side) { 0 -> if (x > 0) i - 1 else -1; 1 -> if (x < width - 1) i + 1 else -1; 2 -> i - width; else -> i + width }
                if (j < 0 || j >= to.size || to[j] != 0 || !belongs(j)) continue
                to[j] = n
                if (top == stack.size) stack = stack.copyOf(top * 2)
                stack[top++] = j
            }
        }
        return size
    }

    /** The lowest point of each column; -1: there is none. */
    private fun low(): IntArray = IntArray(width) { x -> (height - 1 downTo 0).firstOrNull { get(x, it) >= HALF } ?: -1 }

    /**
     * Where the wheels touch the ground. A board laid under the car touches it at two wheels, and the longest piece of
     * that board that touches nothing is between them. A car seen from its corner stands on a third one too.
     */
    fun feet(): List<Spot> {
        val low = low()
        val hull = ArrayList<Int>()
        for (x in 0 until width) {
            if (low[x] < 0) continue
            // y goes down: a point above the line of its neighbours is not touched
            while (hull.size > 1) {
                val a = hull[hull.size - 2]; val b = hull.last()
                if ((low[b] - low[a]).toLong() * (x - a) <= (low[x] - low[a]).toLong() * (b - a)) hull.removeAt(hull.size - 1) else break
            }
            hull += x
        }
        if (hull.size < 2) return listOf(Spot(width * 0.2f, height.toFloat()), Spot(width * 0.8f, height.toFloat()))
        val from = hull.first(); val to = hull.last()
        val i = (0 until hull.size - 1).maxBy { hull[it + 1] - hull[it] }
        fun long(n: Int) = hull[n + 1] - hull[n]
        // along a tyre there are many short pieces: the next wheel is at the end of another long one
        val next = (0 until hull.size - 1).filter { it != i && long(it) >= (to - from) * LEAST_THIRD }.maxByOrNull(::long)
        val at = when {
            long(i) < (to - from) * LEAST_BASE -> listOf(from + (to - from) / 5, to - (to - from) / 5)
            next == null -> listOf(hull[i], hull[i + 1])
            next < i -> listOf(hull[next], hull[i], hull[i + 1])
            else -> listOf(hull[i], hull[i + 1], hull[next + 1])
        }
        // a tyre is flat where it stands: its middle, not the edge of that
        fun middle(x: Int): Float {
            val near = max(1, (to - from) / 200)
            var l = x; var r = x
            while (l > from && low[l - 1] >= low[x] - near && low[l - 1] <= low[x] + near) l--
            while (r < to && low[r + 1] >= low[x] - near && low[r + 1] <= low[x] + near) r++
            return if (r - l > (to - from) / 4) x.toFloat() else (l + r) / 2f
        }
        return at.map { Spot(middle(it), low[it] + 1f) }
    }

    /** The white line around it, [line] points wide, none under it: what stands on the sand has none there. The car itself is in it. */
    fun lined(line: Float): CutMask {
        val far = ceil(line).toInt() + 1
        val aside = IntArray(width * height)
        for (y in 0 until height) {
            var d = FAR
            for (x in 0 until width) { d = if (get(x, y) >= HALF) 0 else min(FAR, d + 1); aside[y * width + x] = d }
            d = FAR
            for (x in width - 1 downTo 0) { d = if (get(x, y) >= HALF) 0 else min(FAR, d + 1); aside[y * width + x] = min(d, aside[y * width + x]) }
        }
        val low = low()
        val first = low.indexOfFirst { it >= 0 }
        val last = low.indexOfLast { it >= 0 }
        val out = CutMask(width, height)
        for (y in 0 until height) for (x in 0 until width) {
            val own = get(x, y)
            // beside the car its line ends a little higher than its corner
            val foot = if (first < 0) 0 else when { x < first -> low[min(last, first + far)] - far; x > last -> low[max(first, last - far)] - far; else -> low[x] }
            var best = Float.MAX_VALUE
            if (y <= foot) for (v in max(0, y - far)..min(height - 1, y + far)) {
                val h = aside[v * width + x]
                if (h <= far) best = min(best, hypot(h.toFloat(), (v - y).toFloat()))
            }
            out[x, y] = max(own, ((line + 0.5f - best).coerceIn(0f, 1f) * 255).roundToInt())
        }
        return out
    }

    companion object {
        const val HALF = 128
        private const val FAR = 10_000
        /** the wheels are at least so far apart, against the length of the car */
        private const val LEAST_BASE = 0.25f
        /** what goes on beyond a wheel is shorter, it is the end of the car */
        private const val LEAST_THIRD = 0.27f
    }
}

/** The finger that takes away what is not the car, and brings back what is; every stroke can be undone. */
class CutBrush(val mask: CutMask) {
    private class Step(val box: CutMask.Box, val before: ByteArray)
    private val steps = ArrayDeque<Step>()
    private var open: ByteArray? = null
    private var touched: CutMask.Box? = null
    val undoes: Boolean get() = steps.isNotEmpty()

    fun begin() { open = mask.points.copyOf(); touched = null }

    /** From one place to another, round, [half] points to each side; what has changed. */
    fun stroke(x0: Float, y0: Float, x1: Float, y1: Float, half: Float, back: Boolean): CutMask.Box? {
        if (open == null) begin()
        val b = CutMask.Box(
            (min(x0, x1) - half - 1).toInt().coerceIn(0, mask.width), (min(y0, y1) - half - 1).toInt().coerceIn(0, mask.height),
            (max(x0, x1) + half + 2).toInt().coerceIn(0, mask.width), (max(y0, y1) + half + 2).toInt().coerceIn(0, mask.height),
        )
        if (b.width <= 0 || b.height <= 0) return null
        val dx = x1 - x0; val dy = y1 - y0
        val long = dx * dx + dy * dy
        for (y in b.top until b.bottom) for (x in b.left until b.right) {
            val t = if (long == 0f) 0f else (((x - x0) * dx + (y - y0) * dy) / long).coerceIn(0f, 1f)
            val part = ((half + 0.5f - hypot(x - x0 - t * dx, y - y0 - t * dy)).coerceIn(0f, 1f) * 255).roundToInt()
            mask[x, y] = if (back) max(mask[x, y], part) else min(mask[x, y], 255 - part)
        }
        touched = touched?.let { CutMask.Box(min(it.left, b.left), min(it.top, b.top), max(it.right, b.right), max(it.bottom, b.bottom)) } ?: b
        return b
    }

    fun end() {
        val all = open ?: return
        open = null
        val b = touched ?: return
        val was = ByteArray(b.width * b.height)
        for (y in 0 until b.height) all.copyInto(was, y * b.width, (b.top + y) * mask.width + b.left, (b.top + y) * mask.width + b.right)
        steps.addLast(Step(b, was))
        while (steps.size > MOST) steps.removeFirst()
    }

    /** What has changed; null: there is nothing to undo. */
    fun undo(): CutMask.Box? {
        end()
        val s = steps.removeLastOrNull() ?: return null
        for (y in 0 until s.box.height) s.before.copyInto(mask.points, (s.box.top + y) * mask.width + s.box.left, y * s.box.width, (y + 1) * s.box.width)
        return s.box
    }

    private companion object { const val MOST = 30 }
}

/** Is a picture cut out already: a good part of it is nothing at all. [alpha]: of some of its points. */
fun cutAlready(alpha: IntArray): Boolean = alpha.isNotEmpty() && alpha.count { it < 16 } >= alpha.size * 0.05f && alpha.any { abs(it - 255) < 16 }
