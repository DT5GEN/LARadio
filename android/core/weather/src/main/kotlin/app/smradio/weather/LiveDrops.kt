package app.smradio.weather

import java.util.Random
import kotlin.math.cbrt
import kotlin.math.hypot

/**
 * The few living drops of a fogged glass, over the still suspension of [Mist]: they grow slowly, those that touch become
 * one, and every [GAP_MIN_MS]..[GAP_MAX_MS] the heaviest runs down — unevenly, taking the drops in its way — and
 * leaves a clear track with beads, which mists over in [TRAIL_MS]. Down is the lower edge of the screen. Units are
 * dp and milliseconds. Only a running drop needs smooth frames ([moving]); otherwise a step in [SLOW_MS] is enough.
 */
class LiveDrops(private val w: Float, private val h: Float, private val random: Random = Random()) {
    class Drop(var x: Float, var y: Float, var r: Float) {
        /** dp per second */
        var v = 0f
            internal set
        var running = false
            internal set
        internal var target = 0f
        internal var changeIn = 0f
        internal var beadIn = 0f
        /** a small one left on a track: it dries instead of growing */
        internal var bead = false
        internal var drift = 0f
        internal var driftTo = 0f
        /** the way of a running drop so far */
        var trail: Trail? = null
            internal set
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

    /** 0..1; below [MIN_FOG] the glass has no big drops */
    var fog = 0f

    val moving: Boolean get() = _drops.any { it.running }

    private var nextRun = gap()

    private fun uni(a: Float, b: Float) = a + random.nextFloat() * (b - a)
    private fun gap() = uni(GAP_MIN_MS, GAP_MAX_MS)

    fun put(d: Drop) { if (_drops.size < MAX) _drops += d }

    /** Time passes. Returns whether there is anything new to draw. */
    fun step(dtMs: Long): Boolean {
        if (fog < MIN_FOG) {
            val had = _drops.isNotEmpty() || _trails.isNotEmpty()
            _drops.clear(); _trails.clear()
            return had
        }
        val s = dtMs / 1000f
        val wanted = (FULL * fog).toInt()
        // at first all at once; later a new one now and then in place of those that ran away
        if (_drops.isEmpty()) repeat(wanted) { put(Drop(uni(0f, w), uni(0f, h), uni(1.2f, 3f))) }
        else if (_drops.count { !it.bead } < wanted && random.nextFloat() < s) put(Drop(uni(0f, w), uni(0f, h), 0.8f))
        for (d in _drops) when {
            d.bead -> d.r -= BEAD_DRY * s
            !d.running && d.r < REST_R -> d.r += GROW * fog * s
        }
        _drops.removeAll { it.bead && it.r < BEAD_GONE }
        nextRun -= dtMs
        if (nextRun <= 0f) {
            nextRun = gap()
            // the heaviest, but not at the very bottom: it needs somewhere to run
            _drops.filter { !it.running && it.y < h * 0.7f }.maxByOrNull { it.r }?.let(::start)
        }
        // while one runs the steps are short; a long one (the app was away) must not throw it across the screen
        val run = s.coerceAtMost(0.1f)
        for (d in _drops.filter { it.running }) run(d, run)
        merge()
        _drops.removeAll { it.y - it.r > h }
        for (t in _trails) if (t.done) t.clear -= dtMs / TRAIL_MS
        _trails.removeAll { it.clear <= 0f }
        return true
    }

    private fun start(d: Drop) {
        d.r = maxOf(d.r, RUN_R)
        d.running = true
        d.v = SLOW_V
        d.changeIn = 0f
        d.beadIn = uni(10f, 30f)
        d.trail = Trail(d.r * 0.8f).also { it.points += d.x; it.points += d.y; _trails += it }
        runs++
    }

    private fun stop(d: Drop) {
        d.running = false
        d.v = 0f
        d.trail?.done = true
        d.trail = null
    }

    private fun run(d: Drop, s: Float) {
        d.changeIn -= s
        if (d.changeIn <= 0f) {
            // it sticks, gives way, sticks again
            d.target = if (random.nextFloat() < 0.25f) uni(SLOW_V, 40f) else uni(130f, FAST_V)
            d.driftTo = uni(-0.14f, 0.14f)
            d.changeIn = uni(0.2f, 0.6f)
        }
        d.v += (d.target - d.v) * (s * 6f).coerceAtMost(1f)
        val dy = d.v * s
        // it leans over little by little: the track bends, it has no corners
        d.drift += (d.driftTo - d.drift) * (dy / 25f).coerceAtMost(1f)
        d.y += dy
        d.x = (d.x + dy * d.drift).coerceIn(0f, w)
        d.r -= dy * LOSS
        d.trail?.points?.let { if (d.y - it.last() >= 2f) { it += d.x; it += d.y } }
        d.beadIn -= dy
        if (d.beadIn <= 0f) {
            d.beadIn = uni(14f, 45f)
            val r = uni(0.6f, 1.1f)
            // above the drop, or it would take the bead back at once
            if (_drops.size < MAX) { put(Drop((d.x + uni(-1f, 1f)).coerceIn(0f, w), d.y - d.r - r - 1.5f, r).apply { bead = true }); beads++ }
        }
        if (d.r < STOP_R || d.y - d.r > h) stop(d)
    }

    private fun merge() {
        var i = 0
        while (i < _drops.size) {
            val a = _drops[i]
            var j = i + 1
            while (j < _drops.size) {
                val b = _drops[j]
                if (hypot(a.x - b.x, a.y - b.y) >= (a.r + b.r) * 0.9f) { j++; continue }
                // the running one goes on, of two still ones the bigger stays; the volumes add up
                val (keep, gone) = if (b.running && !a.running || b.running == a.running && b.r > a.r) b to a else a to b
                keep.r = cbrt(keep.r * keep.r * keep.r + gone.r * gone.r * gone.r).coerceAtMost(MAX_R)
                keep.bead = keep.bead && gone.bead
                if (gone.running) stop(gone)
                if (keep === b) _drops[i] = b
                _drops.removeAt(j)
                if (keep === b) j = i + 1
            }
            i++
        }
    }

    companion object {
        const val MIN_FOG = 0.1f
        const val SLOW_MS = 1_000L
        const val MAX = 90
        const val GAP_MIN_MS = 25_000f
        const val GAP_MAX_MS = 50_000f
        const val TRAIL_MS = 90_000f
        /** drops on a glass misted through and through */
        private const val FULL = 16
        /** dp per second */
        private const val GROW = 0.05f
        /** a bead loses so much of its radius a second, and is gone at this one */
        private const val BEAD_DRY = 0.018f
        private const val BEAD_GONE = 0.3f
        private const val REST_R = 3.6f
        private const val RUN_R = 3.8f
        private const val STOP_R = 1.9f
        private const val MAX_R = 5.5f
        /** radius lost per dp of the way: the water stays on the glass */
        private const val LOSS = 0.015f
        private const val SLOW_V = 12f
        private const val FAST_V = 280f
    }
}
