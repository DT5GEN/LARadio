package app.smradio.clip

import java.nio.Buffer
import java.nio.ShortBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Where long sounds are kept: ten minutes are a hundred megabytes, the memory of an app has no place for them. */
fun interface SoundRoom {
    /** Silent room for [count] samples. */
    fun take(count: Int): ShortBuffer

    companion object { val MEMORY = SoundRoom { ShortBuffer.allocate(it) } }
}

/**
 * Sound of two channels, 16 bits, that is read in bites (D-250). A piece of it, soft edges, another rate are only other
 * ways to read the same sound: nothing is copied, however long it is.
 */
class Pcm internal constructor(val rate: Int, val frames: Int, /** there is sound until this frame, silence after it */ private val sounds: Int, private val source: Source) {
    internal fun interface Source {
        /** [count] frames from [frame] on into [into] from the sample [at]; all of them are inside. */
        fun read(frame: Int, into: ShortArray, at: Int, count: Int)
    }

    val ms: Long get() = frames * 1000L / rate

    /** [count] frames from [frame] on; what is outside is silent. */
    fun read(frame: Int, into: ShortArray, count: Int, at: Int = 0) {
        val from = frame.coerceIn(0, sounds)
        val to = (frame + count).coerceIn(from, sounds)
        into.fill(0, at, at + (from - frame).coerceIn(0, count) * 2)
        if (to > from) source.read(from, into, at + (from - frame) * 2, to - from)
        into.fill(0, at + (to - frame).coerceIn(0, count) * 2, at + count * 2)
    }

    /** All of it at once: only for what is short. */
    val samples: ShortArray by lazy { ShortArray(frames * 2).also { read(0, it, frames) } }

    /** Goes through it once, in bites of [size] frames. */
    inline fun bites(size: Int = BITE, what: (samples: ShortArray, frames: Int) -> Unit) {
        val bite = ShortArray(size * 2)
        var at = 0
        while (at < frames) { val n = min(size, frames - at); read(at, bite, n); what(bite, n); at += n }
    }

    /** The loudest sample, 0..1. */
    fun peak(): Float {
        var top = 0
        bites { b, n -> for (i in 0 until n * 2) top = max(top, abs(b[i].toInt())) }
        return top / FULL
    }

    fun part(from: Int, count: Int): Pcm = Pcm(rate, count, (sounds - from).coerceIn(0, count)) { f, into, at, n -> source.read(from + f, into, at, n) }

    /** From [ms] on to the end; begun in the middle it does not click. */
    fun from(ms: Long): Pcm = if (ms <= 0) this else (rate * ms / 1000).toInt().coerceAtMost(frames).let { part(it, frames - it).faded() }

    /** Comes in and goes out softly, so that a piece out of the middle of a song does not click. */
    fun faded(ms: Int = FADE_MS): Pcm {
        val n = min(rate.toLong() * ms / 1000, sounds / 2L).toInt()
        if (n == 0) return this
        return Pcm(rate, frames, sounds) { f, into, at, count ->
            source.read(f, into, at, count)
            fun soft(frame: Int, part: Int) { val i = at + (frame - f) * 2; for (ch in 0..1) into[i + ch] = (into[i + ch] * part / n).toShort() }
            for (x in f until min(f + count, n)) soft(x, x)
            for (x in max(f, sounds - n) until f + count) soft(x, sounds - 1 - x)
        }
    }

    /** Exactly [count] frames: cut, or again from the beginning ([around]), or silent after the end. */
    fun fitted(count: Int, around: Boolean): Pcm {
        if (count == frames) return this
        if (!around || count < frames || frames == 0) return part(0, count)
        return Pcm(rate, count, count) { f, into, at, n ->
            var done = 0
            while (done < n) {
                val from = (f + done) % frames
                val now = min(frames - from, n - done)
                read(from, into, now, at + done * 2)
                done += now
            }
        }
    }

    /** As loud as [level] says at this moment, 0..1 by ear; from bite to bite it glides. */
    fun led(level: () -> Float): Pcm {
        var last = VolumeLine.gain(level())
        return Pcm(rate, frames, sounds) { f, into, at, n ->
            source.read(f, into, at, n)
            val from = last
            val to = VolumeLine.gain(level())
            last = to
            if (from != 1f || to != 1f) for (i in 0 until n * 2) into[at + i] = (into[at + i] * (from + (to - from) * (i / 2) / n)).toInt().toShort()
        }
    }

    fun at(newRate: Int): Pcm {
        if (newRate == rate) return this
        fun there(n: Int) = (n.toLong() * newRate / rate).toInt()
        val step = rate.toDouble() / newRate
        return Pcm(newRate, there(frames), there(sounds)) { f, into, at, n ->
            val first = (f * step).toInt()
            val few = ShortArray((((f + n) * step).toInt() + 2 - first) * 2)
            read(first, few, few.size / 2)
            for (i in 0 until n) {
                val x = (f + i) * step
                val a = x.toInt().coerceAtMost(sounds - 1)
                val b = min(a + 1, sounds - 1)
                val part = x - a
                for (ch in 0..1) into[at + i * 2 + ch] = (few[(a - first) * 2 + ch] * (1 - part) + few[(b - first) * 2 + ch] * part).toInt().toShort()
            }
        }
    }

    companion object {
        const val FADE_MS = 300
        const val BITE = 4_096
        internal const val FULL = 32768f

        operator fun invoke(rate: Int, samples: ShortArray) = of(rate, ShortBuffer.wrap(samples), samples.size / 2)

        fun of(rate: Int, samples: ShortBuffer, frames: Int) = Pcm(rate, frames, frames) { f, into, at, n -> samples.take(f * 2, into, at, n * 2) }

        fun silence(rate: Int, ms: Long): Pcm = Pcm(rate, (rate * ms / 1000).toInt(), 0) { _, _, _, _ -> }

        /** What a decoder gives, one channel or more, as two; of many the first two are the front ones. */
        fun stereo(from: ShortArray, count: Int, channels: Int, into: ShortArray, at: Int, skip: Int = 0): Int {
            val frames = min(count / max(channels, 1) - skip, (into.size - at) / 2)
            for (f in 0 until frames) {
                into[at + f * 2] = from[(f + skip) * channels]
                into[at + f * 2 + 1] = from[(f + skip) * channels + if (channels > 1) 1 else 0]
            }
            return frames * 2
        }
    }
}

/** Several threads read one buffer: none of them moves its place. The old name of position() is there on every Android. */
internal fun ShortBuffer.take(from: Int, into: ShortArray, at: Int, count: Int) { val b = duplicate(); (b as Buffer).position(from); b.get(into, at, count) }
fun ShortBuffer.lay(to: Int, from: ShortArray, count: Int) { val b = duplicate(); (b as Buffer).position(to); b.put(from, 0, count) }

/** What a decoder gives, laid where it belongs by its time. */
class LaidSound(private val rate: Int, private val frames: Int, private val fromUs: Long, room: SoundRoom = SoundRoom.MEMORY) {
    private val out = room.take(frames * 2)
    private var next = -1L
    private var two = ShortArray(0)

    /** so far there is sound until this frame */
    @Volatile var filled = 0
        private set
    val full: Boolean get() = filled >= frames
    /** what is not there yet is silent in it */
    val pcm: Pcm = Pcm.of(rate, out, frames)

    /** [count] samples of all [channels] that belong to the place [us]. */
    fun put(from: ShortArray, count: Int, channels: Int, us: Long) {
        val by = (us - fromUs) * rate / 1_000_000
        // the times are rounded: one after another without a seam, a real gap in the file stays silent
        val at = if (next >= 0 && abs(by - next) < rate / 50) next else by
        val n = count / max(channels, 1)
        next = at + n
        val skip = (-at).coerceIn(0, n.toLong()).toInt()
        val count2 = min(n - skip.toLong(), frames - (at + skip)).toInt()
        if (count2 <= 0) return
        if (two.size < count2 * 2) two = ShortArray(count2 * 2)
        Pcm.stereo(from, (skip + count2) * channels, channels, two, 0, skip)
        out.lay((at + skip).toInt() * 2, two, count2 * 2)
        filled = max(filled, (at + skip).toInt() + count2)
    }
}
