package app.smradio.weather

import java.util.Random
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow

/**
 * The living drops on the glass of the phone ([w]×[h] dp, see [GlassTurn]), over the still suspension of [Mist]: on a
 * fogged glass they grow slowly, and every [GAP_MIN_MS]..[GAP_MAX_MS] the heaviest runs. A drop runs where the phone is
 * tilted ([pull]) — unevenly, taking the drops in its way — and leaves a clear track with beads, which mists over in
 * [TRAIL_MS]; the small ones hold on, and on a phone that lies all of them do. Those that touch flow together.
 * Units are dp and milliseconds. Only what moves needs smooth frames ([moving]); otherwise a step in [SLOW_MS] is enough.
 */
class LiveDrops(private val w: Float, private val h: Float, private val random: Random = Random()) {
    class Drop(var x: Float, var y: Float, r: Float) {
        /** the water in it: the cube of the radius it comes to */
        var volume = r * r * r
        /** the radius as it is seen: a drop that has taken another swells in a few frames */
        var r = r
            internal set
        /** dp per second */
        var vx = 0f
            internal set
        var vy = 0f
            internal set
        var running = false
            internal set
        /** its outline is a little uneven, each in its own way: 0..1 */
        var shape = 0f
            internal set
        internal var pace = 0f
        internal var changeIn = 0f
        internal var beadIn = 0f
        /** a small one left on a track: it dries instead of growing */
        internal var bead = false
        internal var drift = 0f
        internal var driftTo = 0f
        internal var restMs = 0f
        /** its water has gone over to this one, what is seen of it is drawn in */
        internal var into: Drop? = null
        /** how far it still moves to where the water of the two was */
        internal var shiftX = 0f
        internal var shiftY = 0f
        /** the way of a running drop so far */
        var trail: Trail? = null
            internal set

        internal val full get() = cbrt(volume)
        internal fun size(to: Float) { volume = to * to * to }
        internal val changing get() = into != null || abs(full - r) > 0.05f || abs(shiftX) + abs(shiftY) > 0.05f
    }

    /** The way of a drop: x, y pairs; [clear] 1 → 0 as it mists over. */
    class Trail(val width: Float) {
        val points = ArrayList<Float>()
        var clear = 1f
            internal set
        /** its drop has stopped or left the screen */
        var done = false
            internal set
    }

    private val _drops = ArrayList<Drop>()
    private val _trails = ArrayList<Trail>()
    val drops: List<Drop> get() = _drops
    val trails: List<Trail> get() = _trails

    /** how many have run down and how many beads they have left, for the log and the tests */
    var runs = 0
        private set
    var beads = 0
        private set

    /** 0..1; below [MIN_FOG] no drops grow, and those there are dry up */
    var fog = 0f

    val moving: Boolean get() = _drops.any { it.running || it.changing }

    /** nothing on the glass and nothing to come */
    val empty: Boolean get() = _drops.isEmpty() && _trails.isEmpty() && fog < MIN_FOG

    // the tilt of the phone, and what the drops feel of it: the direction changes smoothly
    private var toX = 0f
    private var toY = 1f
    private var gx = 0f
    private var gy = 1f

    /** The part of gravity along the glass: (0, 1) — upright, (0, 0) — lying. */
    fun pull(x: Float, y: Float) {
        toX = x; toY = y
        // nothing runs: nobody sees how the direction changes
        if (!moving) { gx = x; gy = y }
    }

    /** would a drop that stands start running with the tilt as it is now */
    val restless: Boolean get() = _drops.any { !it.running && it.into == null && heavy(it, hypot(toX, toY)) }

    private var nextRun = gap()

    private fun uni(a: Float, b: Float) = a + random.nextFloat() * (b - a)
    private fun gap() = uni(GAP_MIN_MS, GAP_MAX_MS)

    fun put(d: Drop) {
        if (_drops.size >= MAX) return
        if (d.shape == 0f) d.shape = random.nextFloat()
        _drops += d
    }

    /** Time passes. Returns whether there is anything new to draw. */
    fun step(dtMs: Long): Boolean {
        if (_drops.isEmpty() && _trails.isEmpty() && fog < MIN_FOG) return false
        val s = dtMs / 1000f
        // while one runs the steps are short; a long one (the app was away) must not throw it across the screen
        val run = s.coerceAtMost(0.1f)
        val turn = 1f - exp(-run * 4.5f)
        gx += (toX - gx) * turn
        gy += (toY - gy) * turn
        val pull = hypot(gx, gy)
        if (fog >= MIN_FOG) grow(s)
        for (d in _drops) {
            when {
                d.into != null || d.running -> d.restMs = 0f
                d.bead -> d.size((d.full - BEAD_DRY * s).coerceAtLeast(0f))
                fog < MIN_FOG -> { d.restMs += dtMs; if (d.restMs > REST_MS) d.size((d.full - DRY * s).coerceAtLeast(0f)) }
            }
            settle(d, s)
        }
        _drops.removeAll { it.r < BEAD_GONE }
        nextRun -= dtMs
        if (nextRun <= 0f) {
            nextRun = gap()
            // the heaviest, but not one already at the edge: it needs somewhere to run
            if (fog >= MIN_FOG && pull > 0.25f) _drops.filter { !it.running && it.into == null && ahead(it) > 0.3f }.maxByOrNull { it.volume }?.let {
                it.size(maxOf(it.full, RUN_R))
                start(it)
            }
        }
        for (i in _drops.indices) { val d = _drops[i]; if (!d.running && d.into == null && heavy(d, pull)) start(d) }
        for (d in _drops.filter { it.running }) run(d, run, pull)
        merge()
        _drops.removeAll { d -> outside(d).also { if (it && d.running) stop(d) } }
        for (t in _trails) if (t.done) t.clear -= dtMs / TRAIL_MS
        _trails.removeAll { it.clear <= 0f }
        return true
    }

    private fun grow(s: Float) {
        val wanted = (FULL * fog).toInt()
        // at first all at once; later a new one now and then in place of those that ran away
        if (_drops.isEmpty()) repeat(wanted) { put(Drop(uni(0f, w), uni(0f, h), uni(1.2f, 3f))) }
        else if (_drops.count { !it.bead } < wanted && random.nextFloat() < s) put(Drop(uni(0f, w), uni(0f, h), 0.8f))
        for (d in _drops) if (!d.bead && !d.running && d.into == null && d.full < REST_R) d.size(d.full + GROW * fog * s)
    }

    /** What two drops that have met still change in a few frames. */
    private fun settle(d: Drop, s: Float) {
        val part = 1f - exp(-s * 9f)
        val into = d.into
        if (into != null) {
            d.r *= 1f - part
            d.x += (into.x - d.x) * part
            d.y += (into.y - d.y) * part
            return
        }
        d.r = if (abs(d.full - d.r) < 0.02f) d.full else d.r + (d.full - d.r) * part
        d.x += d.shiftX * part; d.shiftX *= 1f - part
        d.y += d.shiftY * part; d.shiftY *= 1f - part
    }

    private fun heavy(d: Drop, pull: Float) = pull > FLAT && pull * (d.full / HOLD_R).pow(2) > 1f

    private fun outside(d: Drop) = d.x + d.r < 0 || d.y + d.r < 0 || d.x - d.r > w || d.y - d.r > h

    /** how much of the glass lies before [d] the way it would run, 0..1 */
    private fun ahead(d: Drop): Float {
        val ax = abs(gx); val ay = abs(gy)
        return if (ay >= ax) (if (gy > 0) h - d.y else d.y) / h else (if (gx > 0) w - d.x else d.x) / w
    }

    private fun start(d: Drop) {
        d.running = true
        d.pace = 0.05f
        d.changeIn = 0f
        d.beadIn = uni(10f, 30f)
        d.bead = false
        d.trail = Trail(d.full * 0.8f).also { it.points += d.x; it.points += d.y; _trails += it }
        runs++
    }

    private fun stop(d: Drop) {
        d.running = false
        d.vx = 0f; d.vy = 0f
        d.trail?.done = true
        d.trail = null
    }

    private fun run(d: Drop, s: Float, pull: Float) {
        d.changeIn -= s
        if (d.changeIn <= 0f) {
            // it sticks, gives way, sticks again
            d.pace = if (random.nextFloat() < 0.2f) uni(0.05f, 0.15f) else uni(0.6f, 1f)
            d.driftTo = uni(-0.14f, 0.14f)
            d.changeIn = uni(0.2f, 0.6f)
        }
        // half tilted it only crawls
        val v = FAST_V * d.pace * ((pull - FLAT) / (1f - FLAT)).coerceIn(0f, 1f).pow(3)
        val ux = gx / maxOf(pull, 0.01f)
        val uy = gy / maxOf(pull, 0.01f)
        val part = (s * 6f).coerceAtMost(1f)
        d.vx += ((ux - uy * d.drift) * v - d.vx) * part
        d.vy += ((uy + ux * d.drift) * v - d.vy) * part
        val way = hypot(d.vx, d.vy) * s
        // it leans over little by little: the track bends, it has no corners
        d.drift += (d.driftTo - d.drift) * (way / 25f).coerceAtMost(1f)
        d.x += d.vx * s
        d.y += d.vy * s
        d.size((d.full - way * LOSS).coerceAtLeast(0f))
        d.trail?.points?.let { if (hypot(d.x - it[it.size - 2], d.y - it.last()) >= 2f) { it += d.x; it += d.y } }
        d.beadIn -= way
        if (d.beadIn <= 0f && way > 0f) {
            d.beadIn = uni(14f, 45f)
            val r = uni(0.6f, 1.1f)
            // behind the drop, or it would take the bead back at once
            val back = (d.r + r + 1.5f) * s / way
            if (_drops.size < MAX) { put(Drop(d.x - d.vx * back + uni(-1f, 1f), d.y - d.vy * back, r).apply { bead = true }); beads++ }
        }
        if (pull <= FLAT || pull * (d.full / STOP_R).pow(2) < 1f) stop(d)
    }

    private fun merge() {
        for (i in _drops.indices) {
            for (j in i + 1 until _drops.size) {
                val a = _drops[i]
                val b = _drops[j]
                if (a.into != null) break
                if (b.into != null || hypot(a.x - b.x, a.y - b.y) >= (a.r + b.r) * 0.9f) continue
                // the running one goes on, of two still ones the bigger stays; the volumes add up
                val (keep, gone) = if (b.running && !a.running || b.running == a.running && b.volume > a.volume) b to a else a to b
                val all = keep.volume + gone.volume
                if (!keep.running) {
                    keep.shiftX += (gone.x - keep.x) * gone.volume / all
                    keep.shiftY += (gone.y - keep.y) * gone.volume / all
                }
                keep.volume = all.coerceAtMost(MAX_R * MAX_R * MAX_R)
                keep.bead = keep.bead && gone.bead
                keep.restMs = 0f
                gone.volume = 0f
                gone.into = keep
                if (gone.running) stop(gone)
            }
        }
    }

    companion object {
        const val MIN_FOG = 0.1f
        const val SLOW_MS = 1_000L
        const val MAX = 90
        const val GAP_MIN_MS = 25_000f
        const val GAP_MAX_MS = 50_000f
        const val TRAIL_MS = 90_000f
        /** tilted less than this the phone lies: nothing runs */
        const val FLAT = 0.12f
        /** drops on a glass misted through and through */
        private const val FULL = 16
        /** dp per second */
        private const val GROW = 0.05f
        /** a bead loses so much of its radius a second, and is gone at this one */
        private const val BEAD_DRY = 0.018f
        private const val BEAD_GONE = 0.3f
        /** without mist any drop dries, once it has rested a little */
        private const val DRY = 0.04f
        private const val REST_MS = 2_000f
        private const val REST_R = 3.6f
        private const val RUN_R = 3.8f
        /** on an upright phone a bigger one runs by itself; a running one stops when it is smaller than [STOP_R] */
        private const val HOLD_R = 4.1f
        private const val STOP_R = 1.9f
        private const val MAX_R = 9f
        /** radius lost per dp of the way: the water stays on the glass */
        private const val LOSS = 0.015f
        private const val FAST_V = 280f
    }
}
