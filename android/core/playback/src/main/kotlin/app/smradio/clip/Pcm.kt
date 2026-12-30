package app.smradio.clip

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Sound in the memory: two channels one after another, 16 bits. */
class Pcm(val rate: Int, val samples: ShortArray) {
    val frames: Int get() = samples.size / 2
    val ms: Long get() = frames * 1000L / rate

    /** The loudest sample, 0..1. */
    fun peak(): Float = (samples.maxOfOrNull { abs(it.toInt()) } ?: 0) / FULL

    /** The left and the right as one, -1..1. */
    fun mono(frame: Int): Float = if (frame !in 0 until frames) 0f else (samples[frame * 2] + samples[frame * 2 + 1]) / 2f / FULL

    /** Comes in and goes out softly, so that a piece out of the middle of a song does not click. */
    fun faded(ms: Int = FADE_MS): Pcm {
        val n = min(rate.toLong() * ms / 1000, frames / 2L).toInt()
        val out = samples.copyOf()
        for (i in 0 until n) for (ch in 0..1) {
            out[i * 2 + ch] = (out[i * 2 + ch] * i / n).toShort()
            val end = (frames - 1 - i) * 2 + ch
            out[end] = (out[end] * i / n).toShort()
        }
        return Pcm(rate, out)
    }

    /** The same in its place, for a piece that is played while its end is still being read. */
    fun fadeIn(ms: Int = FADE_MS) = fade(ms) { it }
    /** [end]: the frame after the last one. */
    fun fadeOut(end: Int, ms: Int = FADE_MS) = fade(ms) { end - 1 - it }

    private fun fade(ms: Int, place: (Int) -> Int) {
        val n = min(rate * ms / 1000, frames)
        for (i in 0 until n) { val f = place(i); if (f in 0 until frames) for (ch in 0..1) samples[f * 2 + ch] = (samples[f * 2 + ch] * i / n).toShort() }
    }

    /** Exactly [count] frames: cut, or again from the beginning ([around]), or silent after the end. */
    fun fitted(count: Int, around: Boolean): Pcm {
        if (count == frames) return this
        val out = ShortArray(count * 2)
        if (frames > 0) {
            var at = 0
            while (at < out.size) {
                val n = min(samples.size, out.size - at)
                samples.copyInto(out, at, 0, n)
                at += n
                if (!around) break
            }
        }
        return Pcm(rate, out)
    }

    fun at(newRate: Int): Pcm {
        if (newRate == rate || frames == 0) return Pcm(newRate, samples)
        val count = (frames.toLong() * newRate / rate).toInt()
        val out = ShortArray(count * 2)
        val step = rate.toDouble() / newRate
        for (i in 0 until count) {
            val x = i * step
            val a = x.toInt().coerceAtMost(frames - 1)
            val b = min(a + 1, frames - 1)
            val part = x - a
            for (ch in 0..1) out[i * 2 + ch] = (samples[a * 2 + ch] * (1 - part) + samples[b * 2 + ch] * part).toInt().toShort()
        }
        return Pcm(newRate, out)
    }

    companion object {
        const val FADE_MS = 300
        private const val FULL = 32768f

        fun silence(rate: Int, ms: Long) = Pcm(rate, ShortArray((rate * ms / 1000).toInt() * 2))

        /** What a decoder gives, one channel or more, as two; of many the first two are the front ones. */
        fun stereo(from: ShortArray, count: Int, channels: Int, into: ShortArray, at: Int): Int {
            val frames = min(count / max(channels, 1), (into.size - at) / 2)
            for (f in 0 until frames) {
                into[at + f * 2] = from[f * channels]
                into[at + f * 2 + 1] = from[f * channels + if (channels > 1) 1 else 0]
            }
            return frames * 2
        }
    }
}
