package app.smradio.clip

import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** [samples]: the microphone without the song. [found] false: no song was heard in it, it is as it was. */
class Cleaned(
    val samples: ShortBuffer, val paced: Paced?, /** so much weaker the song is where nobody speaks, in decibels, before the rest of it is pressed down */ val lessDb: Double,
    /** what may still be of the song in it, every [Words.STEP_MS], 0..1 */ val left: FloatArray? = null,
) {
    val found: Boolean get() = paced != null
}

/**
 * The song comes out of the loudspeaker while somebody films themselves and speaks, and the microphone hears both (D-251).
 * What the phone played is known to the sample: it is brought to the clock of the microphone ([SongPace]), the way through
 * the loudspeaker and the room is learnt, and what would be heard of it is taken away. Everything goes in bites, from
 * the disk to the disk.
 */
object CleanVoice {
    /** [delay]: the microphone's sample n is about the sample n - delay of what was played. [on] is told how far it is, 0..1; it says false: enough, and there is nothing. */
    /**
     * [aloud]: the song certainly came out of the loudspeaker beside the microphone. If it was too short to find its place,
     * the clocks have to do: the way through the room is learnt with a slip of a few hundredths of a second as well.
     */
    fun of(played: ShortBuffer, said: ShortBuffer, rate: Int, delay: Double, room: SoundRoom = SoundRoom.MEMORY, aloud: Boolean = false, on: (Float) -> Boolean = { true }): Cleaned? {
        var stopped = false
        fun go(part: Float): Boolean { if (!on(part)) stopped = true; return !stopped }
        var seen = 0
        val paced = SongPace.find(played, said, rate, delay) { go(min(0.15f, 0.15f * seen++ / 121)) }
            ?: if (aloud && said.limit() < rate * SongPace.ENOUGH_S && sounds(played)) Paced(delay - rate * SLIP_MS / 1000, 0.0, 0, 0, false) else null
        if (stopped) return null
        if (paced == null) { go(1f); return Cleaned(said, null, 0.0) }
        val size = said.limit()
        val rest = room.take(size)
        val song = room.take(size)
        val filter = RoomFilter()
        val follow = Followed(played, paced, EARLY)
        for (pass in 0..1) if (!filter.pass(follow, said, rest.takeIf { pass == 1 }, song) { go(0.15f + 0.35f * (pass + it)) }) return null
        val out = room.take(size)
        if (!Hush.of(rest, song, out, rate) { go(0.85f + 0.15f * it) }) return null
        go(1f)
        return Cleaned(out, paced, less(said, rest, song, rate), left(song, rate))
    }

    private fun sounds(played: ShortBuffer) = (0 until played.limit()).any { abs(played.get(it).toInt()) > 60 }

    private fun left(song: ShortBuffer, rate: Int): FloatArray {
        val n = rate * Words.STEP_MS / 1000
        val bite = ShortArray(n)
        return FloatArray(song.limit() / n) { song.take(it * n, bite, 0, n); var s = 0.0; for (v in bite) s += v.toDouble() * v; (sqrt(s / n) / Pcm.FULL * LEFT).toFloat() }
    }

    /** By pieces of a fifth of a second in which the song is loud; the best quarter of them is where nobody speaks. */
    private fun less(said: ShortBuffer, rest: ShortBuffer, song: ShortBuffer, rate: Int): Double {
        val n = rate / 5
        val bite = ShortArray(n)
        fun power(of: ShortBuffer, at: Int): Double { of.some(at, bite, n); var s = 1.0; for (v in bite) s += v.toDouble() * v; return s / n }
        val all = (0..said.limit() - n step n).map { Triple(power(song, it), power(said, it), power(rest, it)) }
        if (all.isEmpty()) return 0.0
        val edge = all.map { it.first }.average() / 4
        val by = all.filter { it.first >= edge }.map { 10 * log10(it.second / it.third) }.sorted()
        return by.getOrElse(by.size * 3 / 4) { 0.0 }
    }

    /** the clocks may be wrong to this side as well */
    private const val SLIP_MS = 25
    /** twenty decibels under the song */
    private const val LEFT = 0.1
    /** the first sound may come a little before the loudest one */
    private const val EARLY = 128
}

/**
 * Learns how the song sounds after the loudspeaker and the room: a Kalman filter over the frequencies, in [P] parts of [B]
 * samples. It knows how sure it is of every frequency, so words over the song do not lead it astray.
 */
private class RoomFilter {
    private val m = 2 * B
    private val f = B + 1
    private val waves = Waves(m)
    private val wr = Array(P) { DoubleArray(f) }
    private val wi = Array(P) { DoubleArray(f) }
    /** how wrong each of them may still be */
    private val s = Array(P) { DoubleArray(f) { 1.0 } }
    private val rv = DoubleArray(f) { 1e-2 }

    /** Once through all of it; the next time it begins with what it knows. [rest] null: only to learn. */
    fun pass(played: Followed, said: ShortBuffer, rest: ShortBuffer?, song: ShortBuffer, on: (Float) -> Boolean): Boolean {
        val xr = Array(P) { DoubleArray(f) }
        val xi = Array(P) { DoubleArray(f) }
        val buf = DoubleArray(m)
        val t = DoubleArray(m)
        val er = DoubleArray(f); val ei = DoubleArray(f)
        val yr = DoubleArray(f); val yi = DoubleArray(f)
        val d = DoubleArray(f)
        val mic = ShortArray(B)
        val bite = ShortArray(B)
        val size = said.limit()
        var head = 0
        fun heard() {
            yr.fill(0.0); yi.fill(0.0)
            for (p in 0 until P) {
                val ar = xr[(head + p) % P]; val ai = xi[(head + p) % P]; val br = wr[p]; val bi = wi[p]
                for (k in 0 until f) { yr[k] += ar[k] * br[k] - ai[k] * bi[k]; yi[k] += ar[k] * bi[k] + ai[k] * br[k] }
            }
            waves.inverse(yr, yi, t)
        }
        for (at in 0 until size step B) {
            if (at / B % 40 == 0 && !on(at.toFloat() / size)) return false
            System.arraycopy(buf, B, buf, 0, B)
            played.read(at, buf, B, B)
            head = (head + P - 1) % P
            waves.forward(buf, xr[head], xi[head])
            said.some(at, mic, B)
            heard()
            for (i in 0 until B) { t[B + i] = mic[i] / 32768.0 - t[B + i]; t[i] = 0.0 }
            waves.forward(t, er, ei)
            d.fill(0.0)
            for (p in 0 until P) { val ar = xr[(head + p) % P]; val ai = xi[(head + p) % P]; val sp = s[p]; for (k in 0 until f) d[k] += sp[k] * (ar[k] * ar[k] + ai[k] * ai[k]) }
            // while nothing is played there is nothing to learn, not even how quiet it is
            var plays = false
            for (i in 0 until m) if (abs(buf[i]) > QUIET) { plays = true; break }
            for (k in 0 until f) { if (plays) rv[k] = 0.8 * rv[k] + 0.2 * (er[k] * er[k] + ei[k] * ei[k]); d[k] = 1 / (0.5 * d[k] + rv[k] + 1e-9) }
            for (p in 0 until P) {
                val ar = xr[(head + p) % P]; val ai = xi[(head + p) % P]; val sp = s[p]; val br = wr[p]; val bi = wi[p]
                for (k in 0 until f) {
                    val g = sp[k] * d[k]
                    yr[k] = g * (ar[k] * er[k] + ai[k] * ei[k])
                    yi[k] = g * (ar[k] * ei[k] - ai[k] * er[k])
                }
                // a part knows only its own stretch of time
                waves.inverse(yr, yi, t)
                t.fill(0.0, B, m)
                waves.forward(t, yr, yi)
                for (k in 0 until f) {
                    br[k] += yr[k]; bi[k] += yi[k]
                    // one bite is never enough to be sure
                    val doubt = max(1 - 0.5 * sp[k] * d[k] * (ar[k] * ar[k] + ai[k] * ai[k]), DOUBT)
                    sp[k] = KEEP * doubt * sp[k] + (1 - KEEP) * (br[k] * br[k] + bi[k] * bi[k])
                }
            }
            if (rest == null) continue
            heard()
            val n = min(B, size - at)
            for (i in 0 until n) bite[i] = short(t[B + i] * 32768)
            song.lay(at, bite, n)
            for (i in 0 until n) bite[i] = short(mic[i] - t[B + i] * 32768)
            rest.lay(at, bite, n)
        }
        return true
    }

    private companion object {
        const val B = Followed.BLOCK
        /** a third of a second of the room */
        const val P = 14
        /** a room changes slowly, a hand near the phone faster: by what was measured on real recordings, and the voice stays clean */
        const val KEEP = 0.998
        /** so much of the doubt stays after one bite at least */
        const val DOUBT = 0.8
        const val QUIET = 1e-5
    }
}

internal fun short(v: Double): Short = Math.round(v).coerceIn(-32_768, 32_767).toShort()

/**
 * What is left of the song is pressed down wherever the voice does not stand out of it. A loudspeaker bends the sound, so
 * something is always left, most of it high; and the words are brought up afterwards, with everything that is still
 * between them. How much is left, every frequency says by itself: by how loud the song is, and how quiet the room.
 */
private object Hush {
    private const val F = 1_025
    /** so many frequencies to each side are looked at together: a hiss is wide, a tone is narrow */
    private fun wide(k: Int, rate: Int): Int = (k * rate / N).let { if (it < 2_500) 1 else if (it < 5_000) 1 + (it - 2_500) * (WIDE - 1) / 2_500 else WIDE }

    fun of(rest: ShortBuffer, song: ShortBuffer, out: ShortBuffer, rate: Int, on: (Float) -> Boolean): Boolean {
        val size = rest.limit()
        val waves = Waves(N)
        val soft = DoubleArray(N) { sqrt(0.5 - 0.5 * cos(2 * PI * it / N)) }
        val x = DoubleArray(N)
        val bite = ShortArray(N)
        val er = DoubleArray(F); val ei = DoubleArray(F); val yr = DoubleArray(F); val yi = DoubleArray(F)
        val e = DoubleArray(F); val y = DoubleArray(F)
        val wide = IntArray(F) { wide(it, rate) }
        val sum = DoubleArray(F + 1)
        /** how loud it is there, with its neighbours; all of it together is given back */
        fun look(at: Int, of: ShortBuffer, re: DoubleArray, im: DoubleArray, into: DoubleArray): Double {
            of.some(at, bite, N)
            for (i in 0 until N) x[i] = bite[i] / 32768.0 * soft[i]
            waves.forward(x, re, im)
            for (k in 0 until F) sum[k + 1] = sum[k] + re[k] * re[k] + im[k] * im[k]
            for (k in 0 until F) { val a = max(k - wide[k], 0); val b = min(k + wide[k] + 1, F); into[k] = (sum[b] - sum[a]) / (b - a) }
            return sum[F]
        }
        val starts = 1 - N / HOP..(size - 1) / HOP
        val step = max(1, starts.count() / LOOKS)
        val rests = ArrayList<FloatArray>()
        val songs = ArrayList<FloatArray>()
        val loud = ArrayList<Double>()
        for ((i, s) in (starts step step).withIndex()) {
            if (i % 50 == 0 && !on(0.4f * i * step / starts.count())) return false
            loud += look(s * HOP, song, yr, yi, y)
            look(s * HOP, rest, er, ei, e)
            songs += FloatArray(F) { y[it].toFloat() }
            rests += FloatArray(F) { e[it].toFloat() }
        }
        val edge = loud.average() * 0.05
        val rows = loud.indices.filter { loud[it] > edge }
        if (rows.isEmpty()) return true.also { copy(rest, out) }
        val c = FloatArray(rows.size)
        // where somebody speaks more is there than of the song: that must not be taken for it
        val stays = DoubleArray(F) { k -> for (i in rows.indices) c[i] = rests[rows[i]][k] / (songs[rows[i]][k] + 1e-9f); c.sort(); min(c[(c.size * 0.7).toInt()], 4 * c[(c.size * 0.3).toInt()]).toDouble() }
        val all = FloatArray(rests.size)
        val room = DoubleArray(F) { k -> for (i in rests.indices) all[i] = rests[i][k]; all.sort(); all[all.size / 20] * 2.0 }
        rests.clear(); songs.clear()

        val add = DoubleArray(N)
        /** what of the voice was heard there a moment ago */
        val was = DoubleArray(F)
        val held = DoubleArray(F)
        for ((i, s) in starts.withIndex()) {
            if (i % 50 == 0 && !on(0.4f + 0.6f * i / starts.count())) return false
            look(s * HOP, song, yr, yi, y)
            look(s * HOP, rest, er, ei, e)
            for (k in 0 until F) {
                held[k] = max(y[k], held[k] * HOLD)
                val dirt = OVER * (stays[k] * held[k] + room[k]) + 1e-14
                // what stood out a moment ago does so still: without that it would bubble
                val out1 = max(STEADY * was[k] / dirt + (1 - STEADY) * max(e[k] / dirt - 1, 0.0), 1e-4)
                val g = out1 / (1 + out1)
                was[k] = g * g * e[k]
                val now = max(g, FLOOR)
                er[k] *= now; ei[k] *= now
            }
            waves.inverse(er, ei, x)
            for (j in 0 until N) add[j] += x[j] * soft[j] / 2
            val from = s * HOP
            if (from >= 0) {
                val n = min(HOP, size - from)
                for (j in 0 until n) bite[j] = short(add[j] * 32768)
                out.lay(from, bite, n)
            }
            System.arraycopy(add, HOP, add, 0, N - HOP)
            add.fill(0.0, N - HOP, N)
        }
        return true
    }

    private fun copy(from: ShortBuffer, to: ShortBuffer) {
        val b = ShortArray(Pcm.BITE)
        for (at in 0 until from.limit() step b.size) { val n = min(b.size, from.limit() - at); from.some(at, b, n); to.lay(at, b, n) }
    }

    private const val N = 2_048
    private const val HOP = N / 4
    private const val LOOKS = 1_000
    private const val WIDE = 12
    private const val OVER = 2.0
    private const val FLOOR = 0.01
    private const val HOLD = 0.7
    private const val STEADY = 0.92
}
