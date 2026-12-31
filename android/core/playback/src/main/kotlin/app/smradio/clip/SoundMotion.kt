package app.smradio.clip

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What moves in the picture, frame by frame, by the very sound that is heard (D-243): the bars and the bass of the
 * speakers. Everything is measured against the piece itself, so a quiet song moves as much as a loud one.
 */
class SoundMotion(val fps: Int, private val bars: Array<FloatArray>, private val bass: FloatArray) {
    val frames: Int get() = bass.size

    /** 0..1 for each of [BARS] */
    fun bars(frame: Int): FloatArray = bars.getOrNull(frame) ?: STILL

    /** 0..1: how far the speakers are pushed out */
    fun bass(frame: Int): Float = bass.getOrElse(frame) { 0f }

    /** The bass without its jerks: as much of what comes as of what was. */
    fun nod(frame: Int): Float {
        var sum = 0f
        for (d in -SOFT..SOFT) sum += bass(frame + d) * (SOFT + 1 - kotlin.math.abs(d))
        return sum / ((SOFT + 1) * (SOFT + 1))
    }

    /** The song is turned down: what moves by it calms down too. */
    fun along(line: VolumeLine): SoundMotion {
        if (line == VolumeLine.FULL) return this
        val levels = FloatArray(frames) { line.at(it * 1000L / fps) }
        return SoundMotion(fps, Array(frames) { f -> FloatArray(BARS) { bars[f][it] * levels[f] } }, FloatArray(frames) { bass[it] * levels[it] })
    }

    companion object {
        const val BARS = 22
        const val MINI = 5
        const val FPS = 30
        private const val WINDOW = 2048
        /** frames */
        private const val SOFT = 4
        /** the hat is so many frames behind the head */
        const val LATE = 4
        private const val LOW_HZ = 40.0
        private const val HIGH_HZ = 9_000.0
        private const val BAR_FALL = 0.07f
        private const val BASS_FALL = 0.80f
        /** the loudest bass of a piece moves the speakers in full when it is this part of the whole sound, less moves less */
        private const val REAL_BASS = 0.25f
        /** a band that is almost empty all along is not blown up into a dancing one */
        private const val REAL_BAND = 0.3f
        private const val SILENCE = 0.0005f
        private val STILL = FloatArray(BARS)

        /** The five bars of the player on the sand, out of the big ones. */
        fun mini(bars: FloatArray): FloatArray = FloatArray(MINI) { m ->
            val from = m * BARS / MINI
            val to = (m + 1) * BARS / MINI
            var sum = 0f
            for (i in from until to) sum += bars[i]
            sum / (to - from)
        }

        /** [onPart]: how far it is, 0..1; false from it: it is not wanted any more, what comes back is worth nothing. */
        fun of(pcm: Pcm, frames: Int = (pcm.ms * FPS / 1000).toInt(), fps: Int = FPS, onPart: (Float) -> Boolean = { true }): SoundMotion {
            val levels = Array(frames) { FloatArray(BARS) }
            val bass = FloatArray(frames)
            val peak = pcm.peak()
            if (peak < SILENCE) return SoundMotion(fps, levels, bass)
            val whole = FloatArray(frames)
            val fft = Fft(WINDOW)
            val mag = FloatArray(WINDOW / 2)
            val some = ShortArray(WINDOW * 2)
            val hz = pcm.rate.toDouble() / WINDOW
            val edges = DoubleArray(BARS + 1) { LOW_HZ * (HIGH_HZ / LOW_HZ).pow(it.toDouble() / BARS) }
            fun loud(from: Double, to: Double): Float {
                var sum = 0.0
                var n = 0
                for (i in mag.indices) if (i * hz >= from && i * hz < to) { sum += mag[i] * mag[i]; n++ }
                return if (n == 0) 0f else sqrt(sum / n).toFloat()
            }
            for (f in 0 until frames) {
                if (f % 100 == 0 && !onPart(f.toFloat() / frames)) break
                val middle = (f.toLong() * pcm.rate / fps).toInt()
                pcm.read(middle - WINDOW / 2, some, WINDOW)
                fft.magnitudes({ (some[it * 2] + some[it * 2 + 1]) / 2f / Pcm.FULL / peak }, mag)
                for (b in 0 until BARS) levels[f][b] = ln(1 + 250 * loud(edges[b], max(edges[b + 1], edges[b] + hz)))
                bass[f] = loud(30.0, 110.0)
                whole[f] = mag.max()
            }
            val tops = FloatArray(BARS) { b -> percentile(FloatArray(frames) { levels[it][b] }, 0.99f) }
            val top = tops.max()
            for (f in 0 until frames) for (b in 0 until BARS) {
                val now = (levels[f][b] / max(tops[b], top * REAL_BAND).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
                levels[f][b] = if (f == 0) now else max(now, levels[f - 1][b] - BAR_FALL)
            }
            val low = percentile(bass, 0.10f)
            val high = percentile(bass, 0.96f)
            val strength = (high / (percentile(whole, 0.96f) * REAL_BASS).coerceAtLeast(1e-6f)).coerceAtMost(1f)
            for (f in 0 until frames) {
                // a bass that hums on and on has no beats to stand out of: it holds the speakers half way
                val now = if (high - low < high * 0.1f) 0.5f else ((bass[f] - low) / (high - low)).coerceIn(0f, 1f)
                val pushed = if (strength < 0.15f) 0f else now * strength
                bass[f] = if (f == 0) pushed else max(pushed, bass[f - 1] * BASS_FALL)
            }
            return SoundMotion(fps, levels, bass)
        }

        private fun percentile(of: FloatArray, part: Float): Float {
            if (of.isEmpty()) return 0f
            val sorted = of.sortedArray()
            return sorted[((sorted.size - 1) * part).toInt()]
        }
    }
}
