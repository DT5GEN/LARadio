package app.smradio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The globe seen from far away: a place becomes a point of a sphere of radius 1 once ([read]), a turn of the globe is
 * then a few multiplications for every point ([project]).
 */
internal object GlobeMath {
    private const val RAD = (PI / 180).toFloat()

    /** [x] right and [y] down from the middle, in radiuses; [depth] below zero is the far side. */
    data class Seen(val x: Float, val y: Float, val depth: Float)

    /** Broken lines on the sphere: [xyz] of all the points in a row, line i goes from starts[i] to starts[i + 1]. */
    class Lines(internal val xyz: FloatArray, internal val starts: IntArray) {
        val points: Int get() = xyz.size / 3
        /** the numbers [project] may need */
        val room: Int get() = (points - (starts.size - 1)) * 4
    }

    /** Lines are parted by "/", points by a space; a point is the longitude and the latitude in tenths of a degree. */
    fun read(text: String): Lines = lines(text.trim().split('/').map { line ->
        line.split(' ').map { p -> val comma = p.indexOf(','); Place(p.substring(comma + 1).toInt() / 10f, p.substring(0, comma).toInt() / 10f) }
    })

    /** The meridians and the parallels, every 30 degrees. */
    fun grid(): Lines = lines(
        (0 until 360 step 30).map { lon -> (-90..90 step 5).map { Place(it.toFloat(), lon.toFloat()) } } +
            (-60..60 step 30).map { lat -> (0..360 step 5).map { Place(lat.toFloat(), it.toFloat()) } },
    )

    private fun lines(all: List<List<Place>>): Lines {
        val xyz = FloatArray(all.sumOf { it.size } * 3)
        val starts = IntArray(all.size + 1)
        var n = 0
        for ((i, line) in all.withIndex()) {
            for (p in line) {
                val c = cos(p.lat * RAD)
                xyz[n * 3] = c * sin(p.lon * RAD); xyz[n * 3 + 1] = sin(p.lat * RAD); xyz[n * 3 + 2] = c * cos(p.lon * RAD)
                n++
            }
            starts[i + 1] = n
        }
        return Lines(xyz, starts)
    }

    fun point(p: Place, lon: Float, lat: Float): Seen {
        val c = cos(p.lat * RAD)
        val s = sin(p.lat * RAD)
        val d = (p.lon - lon) * RAD
        val z = c * cos(d)
        return Seen(c * sin(d), -(s * cos(lat * RAD) - z * sin(lat * RAD)), s * sin(lat * RAD) + z * cos(lat * RAD))
    }

    /**
     * Writes to [out] the parts of the lines on the near side of a globe of radius [r] with [lon], [lat] in its middle:
     * x0, y0, x1, y1 of each. Returns how many numbers there are. Makes no objects: it is called for every frame.
     */
    fun project(l: Lines, lon: Float, lat: Float, r: Float, out: FloatArray): Int {
        val sl = sin(lon * RAD); val cl = cos(lon * RAD); val sp = sin(lat * RAD); val cp = cos(lat * RAD)
        val v = l.xyz
        var n = 0
        for (i in 0 until l.starts.size - 1) {
            var px = 0f; var py = 0f; var pd = -1f
            for (k in l.starts[i] until l.starts[i + 1]) {
                val x = v[k * 3]; val y = v[k * 3 + 1]; val z = v[k * 3 + 2]
                val near = x * sl + z * cl
                val sx = r * (x * cl - z * sl); val sy = -r * (y * cp - near * sp); val d = y * sp + near * cp
                if (k > l.starts[i] && (d >= 0f || pd >= 0f)) {
                    // behind the globe the line ends at its edge
                    val t = if (d >= 0f && pd >= 0f) 0f else pd / (pd - d)
                    val hx = px + (sx - px) * t; val hy = py + (sy - py) * t
                    val far = if (t == 0f && pd >= 0f) 1f else r / hypot(hx, hy).coerceAtLeast(1e-3f)
                    if (pd >= 0f) { out[n] = px; out[n + 1] = py } else { out[n] = hx * far; out[n + 1] = hy * far }
                    if (d >= 0f) { out[n + 2] = sx; out[n + 3] = sy } else { out[n + 2] = hx * far; out[n + 3] = hy * far }
                    n += 4
                }
                px = sx; py = sy; pd = d
            }
        }
        return n
    }

    /**
     * The first [n] numbers of [lines] (x0, y0, x1, y1 of each) as ribbons for one drawing: thousands of separate lines
     * are too slow for a frame. Eight corners of each go to [out]: four across its beginning, four across its end, [half]
     * from the middle and [soft] farther, where the colour fades away. Returns how many numbers there are.
     */
    fun ribbons(lines: FloatArray, n: Int, half: Float, soft: Float, out: FloatArray): Int {
        var o = 0
        for (i in 0 until n step 4) {
            val dx = lines[i + 2] - lines[i]; val dy = lines[i + 3] - lines[i + 1]
            val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-6f)
            val ax = -dy / len; val ay = dx / len
            for (end in 0..2 step 2) {
                val x = lines[i + end]; val y = lines[i + end + 1]; val far = half + soft
                out[o] = x - ax * far; out[o + 1] = y - ay * far
                out[o + 2] = x - ax * half; out[o + 3] = y - ay * half
                out[o + 4] = x + ax * half; out[o + 5] = y + ay * half
                out[o + 6] = x + ax * far; out[o + 7] = y + ay * far
                o += 8
            }
        }
        return o
    }

    /** The corners of the triangles of [count] ribbons: three stripes each, two triangles a stripe. */
    fun stripes(count: Int): ShortArray {
        require(count * 8 <= 0x10000) { "$count lines do not fit into one drawing" }
        val out = ShortArray(count * STRIPES)
        var o = 0
        for (r in 0 until count) for (s in 0..2) {
            val a = r * 8 + s
            for (corner in intArrayOf(a, a + 1, a + 4, a + 1, a + 5, a + 4)) out[o++] = corner.toShort()
        }
        return out
    }

    /** the corners of the triangles of one ribbon */
    const val STRIPES = 18

    /** Which of the [places] is nearest to the middle; -1 when there is none. */
    fun nearest(places: List<Place>, lon: Float, lat: Float): Int = places.indices.maxByOrNull { point(places[it], lon, lat).depth } ?: -1

    /** The turn from one longitude to another by the shorter way, over the seam of the map too. */
    fun way(from: Float, to: Float): Float = wrap(to - from)

    fun wrap(lon: Float): Float = (((lon + 180f) % 360f) + 360f) % 360f - 180f
}

/** Where the globe looks and where it turns to. Its angles are read while drawing only. */
internal class GlobeTurn(start: Place) {
    var lon by mutableFloatStateOf(start.lon)
        private set
    var lat by mutableFloatStateOf(level(start.lat))
        private set
    /** it has not come to its place yet: only then are there frames */
    var moving by mutableStateOf(false)
        private set
    private var to = start

    fun aim(p: Place) {
        to = p
        moving = left() > STAND
    }

    fun step(seconds: Float) {
        if (left() < STAND) return jump()
        val k = 1 - exp(-SPEED * seconds)
        lon = GlobeMath.wrap(lon + GlobeMath.way(lon, to.lon) * k)
        lat += (level(to.lat) - lat) * k
    }

    fun jump() {
        lon = to.lon; lat = level(to.lat); moving = false
    }

    /** The finger moved by [dx], [dy] over a globe of radius [r]. */
    fun drag(dx: Float, dy: Float, r: Float) {
        moving = false
        lon = GlobeMath.wrap(lon - dx * GRIP / r)
        lat = (lat + dy * GRIP / r).coerceIn(-80f, 80f)
    }

    private fun left() = maxOf(abs(GlobeMath.way(lon, to.lon)), abs(level(to.lat) - lat))

    private companion object {
        const val SPEED = 4.5f
        const val STAND = 0.05f
        const val GRIP = 70f
        /** a place in the north stands over the middle, not in it: the poles stay at the edges */
        fun level(lat: Float) = (lat * 0.85f).coerceIn(-55f, 60f)
    }
}

/** How the screen of the globe is laid out: [rows] of the drum, is there room for the [globe], [beside]: the drum stands beside the search. */
internal data class GlobeFit(val rows: Int, val globe: Boolean, val beside: Boolean = false) {
    companion object {
        /** the search, the buttons and the gaps */
        private const val FIXED = 122f
        const val ROW = 46f
        private const val LEAST_GLOBE = 90f

        /** [height] in dp; [wide]: the globe is at the left of all the rest. The rows of the drum give way first, the globe last. */
        fun of(height: Float, typing: Boolean, wide: Boolean): GlobeFit {
            if (wide) return GlobeFit(if (!typing && height >= FIXED + 5 * ROW) 5 else 3, globe = height >= FIXED + 2 * ROW, beside = height < FIXED + 2 * ROW)
            val five = !typing && height >= FIXED + 5 * ROW + 2 * LEAST_GLOBE
            return GlobeFit(if (five) 5 else 3, globe = height >= FIXED + 3 * ROW + LEAST_GLOBE)
        }
    }
}
