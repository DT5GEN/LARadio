package app.smradio.clip

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * How loud the song is along a video (D-245): what the slider showed at which moment, 0..1. The song, the voice and
 * the video are kept apart until the file is made, so the line can be drawn anew without filming again.
 */
class VolumeLine(points: List<Point>) {
    data class Point(val ms: Long, val level: Float)

    val points: List<Point> = points.sortedBy { it.ms }.ifEmpty { listOf(Point(0, 1f)) }

    /** The level at [ms], evenly from one point to the next. */
    fun at(ms: Long): Float = at(ms.toFloat())

    internal fun at(ms: Float): Float {
        var low = 0
        var high = points.size
        while (low < high) { val mid = (low + high) / 2; if (points[mid].ms <= ms) low = mid + 1 else high = mid }
        val before = points.getOrNull(low - 1) ?: return points.first().level
        val after = points.getOrNull(low) ?: return before.level
        return before.level + (after.level - before.level) * (ms - before.ms) / (after.ms - before.ms)
    }

    /** This line with another one in it, [fromMs]..[untilMs]. */
    fun redone(part: VolumeLine, fromMs: Long, untilMs: Long): VolumeLine = VolumeLine(
        points.filter { it.ms < fromMs - 1 } + Point(fromMs - 1, at(fromMs - 1)) +
            Point(fromMs, part.at(fromMs)) + part.points.filter { it.ms in fromMs + 1 until untilMs } + Point(untilMs, part.at(untilMs)) +
            Point(untilMs + 1, at(untilMs + 1)) + points.filter { it.ms > untilMs + 1 },
    )

    /** The same line when it is begun at [ms]. */
    fun from(ms: Long): VolumeLine = if (ms <= 0) this else VolumeLine(listOf(Point(0, at(ms))) + points.filter { it.ms > ms }.map { Point(it.ms - ms, it.level) })

    override fun equals(other: Any?) = other is VolumeLine && other.points == points
    override fun hashCode() = points.hashCode()

    /** Writes down what the slider does. */
    class Writer(first: Float, fromMs: Long = 0) {
        private val points = ArrayList<Point>().apply { add(Point(fromMs, first)) }

        @Synchronized
        fun at(ms: Long, level: Float) {
            val last = points.last()
            if (ms <= last.ms) { points[points.lastIndex] = Point(last.ms, level); return }
            // it stood still until now
            if (ms - last.ms > STILL_MS) points += Point(ms - STILL_MS, last.level)
            points += Point(ms, level)
        }

        @Synchronized
        fun line() = VolumeLine(points.toList())
    }

    companion object {
        val FULL = flat(1f)
        fun flat(level: Float) = VolumeLine(listOf(Point(0, level)))

        /** By ear: ten decibels less are heard as half as loud. */
        fun gain(level: Float): Float = level.coerceIn(0f, 1f).pow(BY_EAR)

        private const val BY_EAR = 1.661f
        private const val STILL_MS = 20L
    }
}

/** Puts the sound of a video together. */
object ClipMix {
    /**
     * [song] by its [line], and [voice] over it as it is; as long as the song. Never over the edge: it is held down softly.
     * It is mixed while it is read, from the beginning on; asked for an earlier place it goes from the beginning again.
     */
    fun of(song: Pcm, line: VolumeLine, voice: Pcm?): Pcm =
        if (voice == null && line == VolumeLine.FULL) song else Pcm(song.rate, song.frames, song.frames, Mixed(song, line, voice?.at(song.rate)))

    /** The volume that follows the slider without a click, about 40 ms behind; for the player as well. */
    class Glide(rate: Int, level: Float) {
        private val step = 1 - exp(-1f / (rate * SOFT_S))
        private var target = VolumeLine.gain(level)
        private var now = target

        fun to(level: Float) { target = VolumeLine.gain(level) }
        fun next(): Float { now += (target - now) * step; return now }
    }

    /** Looks a little ahead: before a loud place the volume is already down, after it comes back slowly. */
    private class Mixed(private val song: Pcm, private val line: VolumeLine, private val voice: Pcm?) : Pcm.Source {
        private val ahead = song.rate * AHEAD_MS / 1000
        private val back = 1f / (song.rate * BACK_S)
        private val size = ahead + 1
        /** what is mixed and waits for its turn, around and around */
        private val waits = FloatArray(size * 2)
        /** the smallest volume that is needed within the time ahead stands first, the ones after it are greater */
        private val needAt = IntArray(size + 1)
        private val need = FloatArray(size + 1)
        private var head = 0
        private var tail = 0
        /** the way down is spread over the time ahead */
        private val levels = FloatArray(size)
        private var level = 1f
        private var sum = 0.0
        private var taken = 0
        private var given = 0
        private var glide = Glide(song.rate, line.at(0L))
        private val s = ShortArray(Pcm.BITE * 2)
        private val v = ShortArray(Pcm.BITE * 2)

        private fun begin() { head = 0; tail = 0; level = 1f; sum = 0.0; taken = 0; given = 0; glide = Glide(song.rate, line.at(0L)) }

        @Synchronized
        override fun read(frame: Int, into: ShortArray, at: Int, count: Int) {
            if (frame < given) begin()
            while (given < frame) give(null, 0)
            for (i in 0 until count) give(into, at + i * 2)
        }

        private fun take() {
            val f = taken++
            var n = 1f
            if (f < song.frames) {
                val b = f % Pcm.BITE
                if (b == 0) { song.read(f, s, Pcm.BITE); voice?.read(f, v, Pcm.BITE) }
                // the line is looked at a thousand times a second, the volume glides between
                if (f % LOOK == 0) glide.to(line.at(f * 1000f / song.rate))
                val g = glide.next()
                val left = s[b * 2] * g + v[b * 2]
                val right = s[b * 2 + 1] * g + v[b * 2 + 1]
                val w = f % size * 2
                waits[w] = left; waits[w + 1] = right
                val top = max(abs(left), abs(right))
                if (top > EDGE) n = EDGE / top
            }
            while (tail > head && need[(tail - 1) % need.size] >= n) tail--
            needAt[tail % need.size] = f; need[tail % need.size] = n
            tail++
        }

        private fun give(into: ShortArray?, at: Int) {
            val f = given++
            while (taken <= f + ahead) take()
            while (needAt[head % need.size] < f) head++
            level = min(need[head % need.size], level + back)
            if (f == 0) { levels.fill(level); sum = size.toDouble() * level } else { sum += level - levels[f % size]; levels[f % size] = level }
            if (into == null) return
            val g = (sum / size).toFloat()
            for (ch in 0..1) into[at + ch] = (waits[f % size * 2 + ch] * g).toInt().coerceIn(-32_768, 32_767).toShort()
        }
    }

    private const val LOOK = 44
    private const val SOFT_S = 0.012f
    private const val AHEAD_MS = 5
    private const val BACK_S = 0.4f
    private const val EDGE = 32_000f
}
