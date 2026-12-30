package app.smradio.clip

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Which place of the song was heard at which moment (D-244). The song goes into the video from the file, so a picture
 * has to be laid under the sound that was heard while it was taken. [leadMs]: silence played before the song, in it the
 * player finds its pace. Moments are those of System.nanoTime.
 */
class FilmClock(private val rate: Int, private val leadMs: Long) {
    private var frame = -1L
    private var nanos = 0L

    /** The player says: its sample [frame] comes out at [nanos]. */
    @Synchronized
    fun heard(frame: Long, nanos: Long) { this.frame = frame; this.nanos = nanos }

    /** Null: nothing has been heard yet. */
    @Synchronized
    fun songUs(atNanos: Long): Long? = if (frame < 0) null else frame * 1_000_000 / rate + (atNanos - nanos) / 1000 - leadMs * 1000

    companion object {
        /** Cameras count by a clock with the sleep of the phone ([bootNow]) or without it ([monoNow]): the picture was taken just now. */
        fun toMono(stamp: Long, monoNow: Long, bootNow: Long): Long =
            if (abs(monoNow - stamp) <= abs(bootNow - stamp)) stamp else stamp - (bootNow - monoNow)
    }
}

/** The voice from the microphone. */
object VoiceTake {
    /** [said]: one channel, its first sample was heard at [firstUs] of the song; [count] frames as the song has. */
    fun placed(said: ShortArray, rate: Int, firstUs: Long, count: Int): Pcm {
        val out = ShortArray(count * 2)
        val first = (firstUs * rate / 1_000_000).toInt()
        val up = up(said)
        for (f in max(0, first) until min(count, first + said.size)) {
            val s = (said[f - first] * up).toInt().coerceIn(-32_768, 32_767).toShort()
            out[f * 2] = s; out[f * 2 + 1] = s
        }
        return Pcm(rate, out)
    }

    /** Nothing but zeros: Android gives them when another app has the microphone or its switch is off. A quiet room is never that quiet. */
    fun silent(said: ShortArray): Boolean = said.none { abs(it.toInt()) > 1 }

    /** A microphone is quiet beside a song that was made in a studio. */
    private fun up(said: ShortArray): Float {
        if (said.isEmpty()) return 1f
        val step = (said.size / 200_000).coerceAtLeast(1)
        val some = IntArray(said.size / step) { abs(said[it * step].toInt()) }.apply { sort() }
        val loud = some.getOrElse((some.size * 0.999).toInt()) { 0 }
        return if (loud == 0) 1f else (WANTED / loud).coerceIn(1f, MOST)
    }

    private const val WANTED = 24_000f
    private const val MOST = 4f
}

/** "Quieter while I speak": the song goes down for the words by itself (D-245). Only for a voice without the song in it: with headphones. */
object Quieter {
    fun under(voice: Pcm, line: VolumeLine): VolumeLine {
        val step = voice.rate * STEP_MS / 1000
        val loud = FloatArray(voice.frames / step) { i ->
            var sum = 0.0
            for (f in i * step until (i + 1) * step) { val s = voice.mono(f); sum += s * s }
            sqrt(sum / step).toFloat()
        }
        if (loud.isEmpty()) return line
        val sorted = loud.sortedArray()
        // the room is what is heard a fifth of the time, words stand well above it
        val edge = max(max(sorted[sorted.size / 5] * 3, sorted[(sorted.size * 0.98f).toInt().coerceAtMost(sorted.size - 1)] * 0.15f), LEAST)
        val words = ArrayList<LongRange>()
        for (i in loud.indices) if (loud[i] > edge) {
            val at = i.toLong() * STEP_MS
            val last = words.lastOrNull()
            if (last != null && at - last.last < GAP_MS) words[words.lastIndex] = last.first..at + STEP_MS else words += at..at + STEP_MS
        }
        words.removeAll { it.last - it.first < SHORTEST_MS }
        if (words.isEmpty()) return line
        fun down(ms: Long): Float {
            var most = 0f
            for (w in words) most = max(most, when {
                ms < w.first - BEFORE_MS || ms > w.last + AFTER_MS -> 0f
                ms < w.first -> (ms - w.first + BEFORE_MS).toFloat() / BEFORE_MS
                ms > w.last -> 1 - (ms - w.last).toFloat() / AFTER_MS
                else -> 1f
            })
            return 1 - most * (1 - UNDER)
        }
        return VolumeLine((0..voice.ms step STEP_MS.toLong()).map { VolumeLine.Point(it, line.at(it) * down(it)) })
    }

    private const val STEP_MS = 20
    private const val LEAST = 0.008f
    private const val GAP_MS = 500L
    private const val SHORTEST_MS = 80L
    private const val BEFORE_MS = 150L
    private const val AFTER_MS = 500L
    /** the song under the words, of what it was */
    private const val UNDER = 0.35f
}
