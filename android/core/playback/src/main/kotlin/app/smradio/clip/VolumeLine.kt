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
    /** [song] by its [line], and [voice] over it as it is; as long as the song. Never over the edge: it is held down softly. */
    fun of(song: Pcm, line: VolumeLine, voice: Pcm?): Pcm {
        if (voice == null && line == VolumeLine.FULL) return song
        val out = FloatArray(song.samples.size)
        val v = voice?.at(song.rate)?.samples
        val glide = Glide(song.rate, line.at(0L))
        for (f in 0 until song.frames) {
            // the line is looked at a thousand times a second, the volume glides between
            if (f % LOOK == 0) glide.to(line.at(f * 1000f / song.rate))
            val g = glide.next()
            for (i in f * 2..f * 2 + 1) out[i] = song.samples[i] * g + (if (v != null && i < v.size) v[i].toFloat() else 0f)
        }
        return Pcm(song.rate, held(out, song.rate))
    }

    /** The volume that follows the slider without a click, about 40 ms behind; for the player as well. */
    class Glide(rate: Int, level: Float) {
        private val step = 1 - exp(-1f / (rate * SOFT_S))
        private var target = VolumeLine.gain(level)
        private var now = target

        fun to(level: Float) { target = VolumeLine.gain(level) }
        fun next(): Float { now += (target - now) * step; return now }
    }

    /** Looks a little ahead: before a loud place the volume is already down, after it comes back slowly. */
    private fun held(sound: FloatArray, rate: Int): ShortArray {
        val frames = sound.size / 2
        val ahead = rate * AHEAD_MS / 1000
        val need = FloatArray(frames) { f -> val top = max(abs(sound[f * 2]), abs(sound[f * 2 + 1])); if (top > EDGE) EDGE / top else 1f }
        val out = ShortArray(sound.size)
        if (need.all { it == 1f }) { for (i in out.indices) out[i] = sound[i].toInt().toShort(); return out }
        // the smallest of what is needed within the time ahead, from the end to the beginning
        val least = FloatArray(frames)
        val queue = IntArray(frames)
        var head = 0
        var tail = 0
        for (f in frames - 1 downTo 0) {
            while (tail > head && need[queue[tail - 1]] >= need[f]) tail--
            queue[tail++] = f
            while (queue[head] > f + ahead) head++
            least[f] = need[queue[head]]
        }
        val back = 1f / (rate * BACK_S)
        var level = 1f
        for (f in 0 until frames) { level = min(least[f], level + back); least[f] = level }
        // the way down is spread over the time ahead
        var sum = (ahead + 1).toDouble() * least.firstOrNull().let { it ?: 1f }
        for (f in 0 until frames) {
            sum += least[f] - least[max(0, f - ahead - 1)]
            val g = (sum / (ahead + 1)).toFloat()
            for (i in f * 2..f * 2 + 1) out[i] = (sound[i] * g).toInt().coerceIn(-32_768, 32_767).toShort()
        }
        return out
    }

    private const val LOOK = 44
    private const val SOFT_S = 0.012f
    private const val AHEAD_MS = 5
    private const val BACK_S = 0.4f
    private const val EDGE = 32_000f
}
