package app.smradio.weather

import java.util.Random
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The living drops on the glass of the phone ([w]×[h] dp, see [GlassTurn]), over the still suspension of [Mist]: on a
 * fogged glass they grow slowly, and every [GAP_MIN_MS]..[GAP_MAX_MS] the heaviest runs. A drop runs where the phone is
 * tilted ([pull]) — unevenly, taking the drops in its way — and leaves a clear track with beads, which mists over in
 * [TRAIL_MS]. Rain adds drops of its own, a flake of snow ([Flake]) melts into one. Each holds on up to a size of its
 * own, on a phone that lies all of them do; those that touch flow together, so the big ones come. A big one is a real
 * lens, and lest it hide a name for long, it runs or dries in half a minute.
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
        /** upright, a bigger one than this runs by itself */
        internal var hold = 0f
        /** how long it has stood as a middle one or, from then on, as a [large] one, and how long it will */
        internal var standMs = 0f
        internal var patience = 0f
        internal var large = false
        /** chosen by the rain to become so big */
        internal var goal = 0f
        /** it has stood long enough */
        internal var dries = false
        /** in a mist it grows up to this */
        internal var limit = REST_R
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
        /** little by little, seen at once: no smooth frames for that */
        internal fun grow(by: Float) {
            val was = full
            size((was + by).coerceAtLeast(0f))
            r = (r + full - was).coerceAtLeast(0f)
        }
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

    /** A flake: first it falls onto the glass, then it lies and melts into a drop. */
    class Flake(var x: Float, var y: Float, val r: Float, val pattern: Int, angle: Float, internal val airMs: Float, internal val meltMs: Float) {
        /** degrees, on the glass */
        var angle = angle
            internal set
        internal var ms = 0f
        internal var speed = 0f
        internal var spin = 0f
        internal var sway = 0f
        /** where it will sit, about */
        internal var toX = 0f
        internal var toY = 0f
        val landed get() = ms >= airMs
        /** 0 far from the glass, 1 on it */
        val near get() = (ms / airMs).coerceAtMost(1f)
        /** 0 a whole crystal, 1 a drop */
        val melt get() = ((ms - airMs) / meltMs).coerceIn(0f, 1f)
        /** the radius of the water that has gathered round what is left */
        val water get() = r * (0.30f + 0.36f * melt)
        /** the unevenness of that water, kept by the drop */
        val shape get() = (pattern + 1f) / SnowCrystal.PATTERNS
    }

    private val _flakes = ArrayList<Flake>()
    val flakes: List<Flake> get() = _flakes

    /** how many flakes have become drops */
    var melted = 0
        private set
    private val _drops = ArrayList<Drop>()
    private val _trails = ArrayList<Trail>()
    val drops: List<Drop> get() = _drops
    val trails: List<Trail> get() = _trails

    /** how many have run down and how many beads they have left, for the log and the tests */
    var runs = 0
        private set
    var beads = 0
        private set
    /** how many times two have flowed together */
    var merges = 0
        private set

    /** 0..1; below [MIN_FOG] no drops grow, and those there are dry up */
    var fog = 0f

    /** what falls now */
    var fall = Fall.NONE

    val moving: Boolean get() = _drops.any { it.running || it.changing } || _flakes.any { !it.landed }

    /** something changes, but slowly: new drops of the rain, melting flakes */
    val busy: Boolean get() = fall != Fall.NONE || _flakes.isNotEmpty()

    /** nothing on the glass and nothing to come */
    val empty: Boolean get() = _drops.isEmpty() && _trails.isEmpty() && fog < MIN_FOG && !busy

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
    private var nextFlake = 0f

    private fun uni(a: Float, b: Float) = a + random.nextFloat() * (b - a)
    private fun gap() = uni(GAP_MIN_MS, GAP_MAX_MS)

    fun put(d: Drop) {
        if (_drops.size >= MAX) return
        if (d.shape == 0f) d.shape = random.nextFloat()
        if (d.hold == 0f) d.hold = uni(HOLD_MIN, HOLD_MAX)
        d.patience = uni(PATIENCE_MIN_MS, PATIENCE_MAX_MS)
        _drops += d
    }

    /** Time passes. Returns whether there is anything new to draw. */
    fun step(dtMs: Long): Boolean {
        if (empty) return false
        val s = dtMs / 1000f
        // while one runs the steps are short; a long one (the app was away) must not throw it across the screen
        val run = s.coerceAtMost(0.1f)
        val turn = 1f - exp(-run * 4.5f)
        gx += (toX - gx) * turn
        gy += (toY - gy) * turn
        val pull = hypot(gx, gy)
        if (fog >= MIN_FOG) grow(s)
        if (fall.rain > 0) rain(s.coerceAtMost(1f))
        snow(dtMs.coerceAtMost(1_000L).toFloat(), run, pull)
        for (d in _drops) {
            when {
                d.into != null || d.running -> { d.restMs = 0f; d.standMs = 0f; d.dries = false }
                d.bead -> d.size((d.full - BEAD_DRY * s).coerceAtLeast(0f))
                d.dries -> d.grow(-(DRY_FAST + d.full * DRY_PART) * s)
                d.full >= MIDDLE -> stand(d, dtMs, pull)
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
        for (t in _trails) if (t.done) t.clear -= dtMs / if (fog < MIN_FOG) TRAIL_MS / 8 else TRAIL_MS
        _trails.removeAll { it.clear <= 0f }
        return true
    }

    private fun stand(d: Drop, dtMs: Long, pull: Float) {
        val large = d.full >= LARGE
        if (large && !d.large) d.standMs = 0f
        d.large = large
        d.standMs += dtMs
        if (d.standMs < d.patience) return
        // in a mist one runs now and then as it is, and a phone that almost lies would only make it crawl
        if (large && fog < MIN_FOG && pull > 0.45f) start(d) else d.dries = true
    }

    private fun grow(s: Float) {
        val wanted = (FULL * fog).toInt()
        // at first all at once; later a new one now and then in place of those that ran away
        if (_drops.isEmpty()) repeat(wanted) { put(Drop(uni(0f, w), uni(0f, h), uni(1.2f, 3f))) }
        else if (_drops.count { !it.bead } < wanted && random.nextFloat() < s) put(Drop(uni(0f, w), uni(0f, h), 0.8f))
        for (d in _drops) if (!d.bead && !d.running && d.into == null && !d.dries && d.full < d.limit) d.grow((if (d.limit > REST_R) GROW_BIG else GROW) * fog * s)
        // a few of them become big
        if (_drops.count { it.limit > REST_R && !it.dries && !it.running } < FOG_BIG * fog && random.nextFloat() < s * 0.3f) {
            _drops.filter { it.limit == REST_R && !it.bead && !it.running && it.into == null && !it.dries }.maxByOrNull { it.volume }?.let { it.limit = uni(8.8f, 10.4f); it.hold = HOLD_MAX }
        }
    }

    private fun rain(s: Float) {
        val p = fall.rain
        var n = (0.8f + 8f * p.pow(1.4f)) * s
        while (n > 0 && random.nextFloat() < n) {
            n -= 1f
            // mostly small ones; the harder it rains the more there are to look through
            val r = if (random.nextFloat() < 0.12f + 0.2f * p) uni(2.2f, 2.8f + p) else uni(0.8f, 1.3f + 0.8f * p)
            fallen(Drop(uni(0f, w), uni(0f, h), r))
        }
        // as many middle and big ones as such a rain has; the big ones flow together from middle ones
        val still = _drops.filter { !it.running && it.into == null }
        if (still.count { it.full >= MIDDLE && it.full < BIG } < middle(p) && random.nextFloat() < s * MIDDLE_RATE) {
            fallen(Drop(uni(0.03f, 0.97f) * w, uni(0.03f, 0.97f) * h, uni(4.3f, 6.6f)))
        }
        if (still.count { it.full >= BIG } < big(p) && random.nextFloat() < s * BIG_RATE) {
            still.filter { !it.dries && it.goal == 0f && it.full >= MIDDLE && it.full < BIG }.maxByOrNull { it.volume }?.let { it.goal = uni(8.6f, BIGGEST); feed(it) }
        }
        for (d in still) if (d.goal > d.full * 1.03f && !d.dries && random.nextFloat() < s * FEED_RATE) feed(d)
    }

    /** One falls so close to [d] that they flow together. */
    private fun feed(d: Drop) {
        // what has flowed together from many holds on by all their edges
        d.hold = maxOf(d.hold, d.goal * 1.05f)
        val r = cbrt(d.goal.pow(3) - d.volume).coerceIn(2.5f, 7f)
        val a = uni(0f, 6.28f)
        val far = (d.r + r) * 0.8f
        fallen(Drop((d.x + cos(a) * far).coerceIn(0f, w), (d.y + sin(a) * far).coerceIn(0f, h), r))
    }

    /** When there are too many the smallest makes room. */
    private fun fallen(d: Drop) {
        if (_drops.size >= MAX) _drops.filter { !it.running && it.into == null }.minByOrNull { it.volume }?.let(_drops::remove)
        put(d)
    }

    private fun snow(ms: Float, s: Float, pull: Float) {
        if (fall.snow > 0) {
            nextFlake -= ms
            val most = 4 + (8 * fall.snow).roundToInt()
            if (nextFlake <= 0f && _flakes.size < most) {
                nextFlake = uni(0.6f, 1.4f) * 12_000f / most
                _flakes += flake(pull)
            }
        }
        var i = 0
        while (i < _flakes.size) {
            val f = _flakes[i]
            val air = !f.landed
            f.ms += ms
            if (air) {
                val sway = 14f * cos(f.ms / 420f + f.sway)
                f.x += (gx * f.speed - gy * sway) * s
                f.y += (gy * f.speed + gx * sway) * s
                f.angle += f.spin * s
            } else if (_drops.any { it.running && hypot(it.x - f.x, it.y - f.y) < it.r + f.r * 0.6f }) f.ms += ms * 12
            val gone = f.landed && (f.x < 0 || f.y < 0 || f.x > w || f.y > h)
            if (f.melt >= 1f && !gone) { melted++; put(Drop(f.x, f.y, f.water).also { it.shape = f.shape; it.standMs = MELTED_MS }) }
            if (gone || f.melt >= 1f) _flakes.removeAt(i) else i++
        }
    }

    private fun flake(pull: Float): Flake {
        val air = uni(1_600f, 3_400f)
        val speed = uni(55f, 105f)
        // where it will sit, and from there back the way it comes
        // apart from the others: of a few places the one with most room
        val spots = List(6) { uni(0.05f, 0.95f) * w to uni(0.04f, 0.96f) * h }
        val (x, y) = spots.maxBy { (x, y) -> _flakes.minOfOrNull { hypot(it.toX - x, it.toY - y) } ?: 0f }
        val back = speed * air / 1000f * if (pull > FLAT) 1f else 0f
        val pattern = (0 until SnowCrystal.PATTERNS).filter { p -> _flakes.none { it.pattern == p } }.let { it[random.nextInt(it.size)] }
        val r = FLAKE_MIN + (FLAKE_MAX - FLAKE_MIN) * (random.nextFloat() + random.nextFloat()) / 2
        return Flake(x - gx * back, y - gy * back, r, pattern, uni(0f, 60f), air, uni(8_000f, 12_000f)).also {
            it.speed = speed
            it.toX = x; it.toY = y
            it.spin = uni(-50f, 50f)
            it.sway = uni(0f, 6f)
        }
    }

    /** A finger goes from one place of the glass to another: takes the water in its way. Returns whether there was any. */
    fun wipe(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        val len2 = (x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0)
        fun under(x: Float, y: Float, r: Float): Boolean {
            val t = if (len2 == 0f) 0f else (((x - x0) * (x1 - x0) + (y - y0) * (y1 - y0)) / len2).coerceIn(0f, 1f)
            return hypot(x - x0 - (x1 - x0) * t, y - y0 - (y1 - y0) * t) < GlassTouch.SPOT_R + r * 0.3f
        }
        val some = _drops.removeAll { d -> under(d.x, d.y, d.r).also { if (it && d.running) stop(d) } }
        return _flakes.removeAll { it.landed && under(it.x, it.y, it.r) } || some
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

    private fun heavy(d: Drop, pull: Float) = pull > FLAT && pull * (d.full / d.hold).pow(2) > 1f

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
        d.limit = REST_R
        d.goal = 0f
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
                // the bigger edge holds better
                keep.hold = maxOf(keep.hold, gone.hold)
                keep.goal = maxOf(keep.goal, gone.goal)
                merges++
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
        const val MAX = 120
        /** a step so often is enough for new drops of the rain and for melting flakes */
        const val BUSY_MS = 150L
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
        /** on an upright phone one bigger than something between these runs by itself; a running one stops when it is smaller than [STOP_R] */
        private const val HOLD_MIN = 6f
        private const val HOLD_MAX = 11f
        private const val STOP_R = 1.9f
        private const val MAX_R = 14f

        /** the radius from which a drop is a middle one, and a big one */
        private const val MIDDLE = 4f
        private const val BIG = 8f
        /** a little less than [BIG]: from here on its time is counted anew */
        private const val LARGE = 7.5f
        private const val PATIENCE_MIN_MS = 18_000f
        private const val PATIENCE_MAX_MS = 30_000f
        /** the water of a flake has lain there already */
        private const val MELTED_MS = 12_000f
        /** a drop that has stood long enough loses so much of its radius a second, and this part of it */
        private const val DRY_FAST = 0.2f
        private const val DRY_PART = 0.05f

        /** how many middle and big drops stand on the glass in a rain of the strength [p] */
        private fun middle(p: Float) = if (p <= 0.6f) 2f + 8.5f * ((p - 0.25f) / 0.35f).coerceAtLeast(0f) else 10.5f + 8.5f * (p - 0.6f) / 0.4f
        private fun big(p: Float) = if (p <= 0.6f) 3.3f * ((p - 0.25f) / 0.35f).coerceAtLeast(0f) else 3.3f + 4.4f * (p - 0.6f) / 0.4f
        /** so many a second come while there are fewer than that */
        private const val MIDDLE_RATE = 2f
        private const val BIG_RATE = 0.7f
        private const val FEED_RATE = 0.5f
        /** the rain makes them no bigger */
        private const val BIGGEST = 13f

        /** on a glass misted through and through so many are growing big */
        private const val FOG_BIG = 5
        private const val GROW_BIG = 0.4f
        /** a flake, from the middle to the tip */
        const val FLAKE_MIN = 6f
        const val FLAKE_MAX = 14f
        /** radius lost per dp of the way: the water stays on the glass */
        private const val LOSS = 0.015f
        private const val FAST_V = 280f
    }
}
