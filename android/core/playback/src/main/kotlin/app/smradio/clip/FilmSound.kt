package app.smradio.clip

import java.nio.ShortBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Which place of the song was heard at which moment (D-244). The song goes into the video from the file, so a picture
 * has to be laid under the sound that was heard while it was taken. [leadMs]: silence played before the song, in it the
 * player finds its pace. Moments are those of System.nanoTime.
 */
class FilmClock(private val rate: Int, private val leadMs: Long) {
    private var frame = -1L
    private var nanos = 0L
    private var firstNanos = 0L
    /** a moment near the beginning */
    private var earlyFrame = -1L
    private var earlyNanos = 0L

    /** The player says: its sample [frame] comes out at [nanos]. */
    @Synchronized
    fun heard(frame: Long, nanos: Long) {
        if (this.frame < 0) firstNanos = nanos
        this.frame = frame; this.nanos = nanos
        // the first numbers of a player are not to be trusted yet
        if (earlyFrame < 0 && nanos - firstNanos >= SETTLED_NS) { earlyFrame = frame; earlyNanos = nanos }
    }

    /** Null: nothing has been heard yet. */
    @Synchronized
    fun songUs(atNanos: Long): Long? {
        if (frame < 0) return null
        // no crystal is exact: between what was heard at first and now the player's own pace counts, not the one on paper
        val far = nanos - earlyNanos
        val pace = if (earlyFrame >= 0 && far >= FAR_NS && atNanos < nanos) (frame - earlyFrame) * 1e6 / rate / (far / 1e3) else 1.0
        return frame * 1_000_000 / rate + ((atNanos - nanos) / 1e3 * pace).toLong() - leadMs * 1000
    }

    companion object {
        private const val SETTLED_NS = 1_000_000_000L
        private const val FAR_NS = 10_000_000_000L

        /** Cameras count by a clock with the sleep of the phone ([bootNow]) or without it ([monoNow]): the picture was taken just now. */
        fun toMono(stamp: Long, monoNow: Long, bootNow: Long): Long =
            if (abs(monoNow - stamp) <= abs(bootNow - stamp)) stamp else stamp - (bootNow - monoNow)
    }
}

/** The voice from the microphone. */
object VoiceTake {
    /**
     * [said]: one channel; its first sample was heard at [firstUs] of the song and its end at [lastUs], for a microphone
     * has a pace of its own. [count] frames as the song has. [left]: what may still be of the song in it, every
     * [Words.STEP_MS]: that is no voice.
     */
    fun placed(said: ShortBuffer, rate: Int, firstUs: Long, lastUs: Long, count: Int, left: FloatArray? = null): Pcm {
        val size = said.limit()
        val first = (firstUs * rate / 1_000_000).toInt()
        val real = (lastUs - firstUs) * rate / 1e6
        // less than this is only the trembling of the clocks, more is a clock that was wrong
        val step = if (size > 0 && real > 0 && abs(size - real) in rate / 500.0..size / 200.0) size / real else 1.0
        val until = (first + size / step).toLong().coerceIn(0, count.toLong()).toInt()
        val up = up(said, rate, left)
        val each = rate * Words.STEP_MS / 1000
        return Pcm(rate, count, until) { f, into, at, n ->
            val low = ((f - first) * step).toInt().coerceIn(0, size)
            val high = (((f + n - first) * step).toInt() + 2).coerceIn(low, size)
            val some = ShortArray(high - low)
            said.take(low, some, 0, some.size)
            for (i in 0 until n) {
                val x = ((f + i - first) * step).toInt()
                val s = if (f + i < first || x - low >= some.size) 0 else (some[x - low] * up.at(x.toFloat() / each)).toInt().coerceIn(-32_768, 32_767).toShort()
                into[at + i * 2] = s; into[at + i * 2 + 1] = s
            }
        }
    }

    /** Nothing but zeros: Android gives them when another app has the microphone or its switch is off. A quiet room is never that quiet. */
    fun silent(said: ShortBuffer): Boolean = (0 until said.limit()).none { abs(said.get(it).toInt()) > 1 }

    /** A microphone is quiet beside a song that was made in a studio: the words are brought up, the room between them stays as it is. */
    private fun up(said: ShortBuffer, rate: Int, left: FloatArray?): FloatArray {
        val step = rate * Words.STEP_MS / 1000
        val bite = ShortArray(step)
        val n = said.limit() / step
        val tops = IntArray(n)
        val loud = FloatArray(n) {
            said.take(it * step, bite, 0, step)
            var sum = 0.0
            for (v in bite) { sum += v.toDouble() * v; tops[it] = max(tops[it], abs(v.toInt())) }
            (sqrt(sum / step) / Pcm.FULL).toFloat()
        }
        val words = Words.of(loud, LEAST, left)
        val inWords = words.flatMap { w -> (w.first / Words.STEP_MS until w.last / Words.STEP_MS).mapNotNull { tops.getOrNull(it.toInt()) } }.sorted()
        if (inWords.isEmpty()) return FloatArray(0)
        // a cough or a knock is not the voice
        val by = (WANTED / inWords[(inWords.size * 0.98f).toInt().coerceAtMost(inWords.size - 1)].coerceAtLeast(1)).coerceIn(1f, MOST)
        return FloatArray(n) { 1 + (by - 1) * Words.near(words, it.toLong() * Words.STEP_MS, BEFORE_MS, AFTER_MS) }
    }

    /** between two of them evenly; nothing: as it is */
    private fun FloatArray.at(place: Float): Float {
        if (isEmpty()) return 1f
        val a = place.toInt().coerceIn(0, size - 1)
        val b = (a + 1).coerceAtMost(size - 1)
        return this[a] + (this[b] - this[a]) * (place - a).coerceIn(0f, 1f)
    }

    private const val WANTED = 24_000f
    /** more would bring up what is left of the song between the words too (D-253) */
    private const val MOST = 8f
    private const val LEAST = 0.002f
    private const val BEFORE_MS = 100L
    private const val AFTER_MS = 300L
}

/** Where somebody speaks, by how loud every [STEP_MS] is. */
internal object Words {
    const val STEP_MS = 20

    /** [least]: quieter than this is no word; [left]: neither is what is not louder than that. */
    fun of(loud: FloatArray, least: Float, left: FloatArray? = null): List<LongRange> {
        if (loud.isEmpty()) return emptyList()
        val sorted = loud.sortedArray()
        // the room is what is heard a fifth of the time, words stand well above it
        val edge = max(max(sorted[sorted.size / 5] * 3, sorted[(sorted.size * 0.98f).toInt().coerceAtMost(sorted.size - 1)] * 0.15f), least)
        val words = ArrayList<LongRange>()
        for (n in loud.indices) if (loud[n] > edge && loud[n] > (left?.getOrNull(n) ?: 0f)) {
            val at = n.toLong() * STEP_MS
            val last = words.lastOrNull()
            if (last != null && at - last.last < GAP_MS) words[words.lastIndex] = last.first..at + STEP_MS else words += at..at + STEP_MS
        }
        words.removeAll { it.last - it.first < SHORTEST_MS }
        return words
    }

    /** 1 in a word, 0 far from it. */
    fun near(words: List<LongRange>, ms: Long, before: Long, after: Long): Float {
        // of thousands of words only the last one that has begun and the next one can be near
        val next = words.binarySearch { if (it.first <= ms) -1 else 1 }.let { -it - 1 }
        var most = 0f
        words.getOrNull(next - 1)?.let { most = if (ms <= it.last) 1f else 1 - (ms - it.last).toFloat() / after }
        words.getOrNull(next)?.let { most = max(most, 1 - (it.first - ms).toFloat() / before) }
        return most.coerceIn(0f, 1f)
    }

    private const val GAP_MS = 500L
    private const val SHORTEST_MS = 80L
}

/** "Quieter while I speak": the song goes down for the words by itself (D-245). Only for a voice without the song in it: with headphones. */
object Quieter {
    /** How far down, [under]: of what it was, as the slider counts: 4, 9 and 15 decibels (D-254). */
    enum class Force(val under: Float) { WEAK(0.75f), USUAL(0.55f), STRONG(0.35f) }

    /** Counted from [line]: what the listener has drawn stays. */
    fun under(voice: Pcm, line: VolumeLine, force: Force = Force.USUAL): VolumeLine {
        val step = voice.rate * STEP_MS / 1000
        val loud = FloatArray(voice.frames / step)
        var i = 0
        voice.bites(step) { b, n ->
            var sum = 0.0
            for (f in 0 until n) { val s = (b[f * 2] + b[f * 2 + 1]) / 2f / Pcm.FULL; sum += s * s }
            if (i < loud.size) loud[i++] = sqrt(sum / step).toFloat()
        }
        val words = Words.of(loud, LEAST)
        if (words.isEmpty()) return line
        fun down(ms: Long): Float = 1 - Words.near(words, ms, BEFORE_MS, AFTER_MS) * (1 - force.under)
        return VolumeLine((0..voice.ms step STEP_MS.toLong()).map { VolumeLine.Point(it, line.at(it) * down(it)) })
    }

    private const val STEP_MS = Words.STEP_MS
    private const val LEAST = 0.008f
    private const val BEFORE_MS = 150L
    private const val AFTER_MS = 500L
}
