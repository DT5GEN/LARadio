package app.smradio.clip

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A piece of sound as its frequencies and back: [size] samples (a power of two), size / 2 + 1 frequencies. Not for two threads at once. */
class Waves(val size: Int) {
    private val half = size / 2
    private val re = DoubleArray(half)
    private val im = DoubleArray(half)
    /** the turns of one step stand in a row, step after step */
    private val wr = DoubleArray(half)
    private val wi = DoubleArray(half)
    private val tr = DoubleArray(half + 1) { cos(2 * PI * it / size) }
    private val ti = DoubleArray(half + 1) { -sin(2 * PI * it / size) }
    private val swap = IntArray(half)

    init {
        var len = 1
        while (len < half) { for (k in 0 until len) { wr[len + k] = cos(PI * k / len); wi[len + k] = -sin(PI * k / len) }; len *= 2 }
        for (i in 1 until half) swap[i] = (swap[i shr 1] shr 1) or (if (i and 1 == 1) half shr 1 else 0)
    }

    /** Two real samples travel as one complex number, so the work is half as much. */
    fun forward(x: DoubleArray, outRe: DoubleArray, outIm: DoubleArray) {
        for (i in 0 until half) { val s = swap[i]; re[s] = x[2 * i]; im[s] = x[2 * i + 1] }
        turn()
        for (k in 0..half) {
            val a = k % half
            val b = (half - k) % half
            val er = (re[a] + re[b]) / 2; val ei = (im[a] - im[b]) / 2
            val or = (im[a] + im[b]) / 2; val oi = (re[b] - re[a]) / 2
            outRe[k] = er + or * tr[k] - oi * ti[k]
            outIm[k] = ei + or * ti[k] + oi * tr[k]
        }
    }

    fun inverse(inRe: DoubleArray, inIm: DoubleArray, x: DoubleArray) {
        for (k in 0 until half) {
            val b = half - k
            val er = inRe[k] + inRe[b]; val ei = inIm[k] - inIm[b]
            val dr = inRe[k] - inRe[b]; val di = inIm[k] + inIm[b]
            val or = dr * tr[k] + di * ti[k]
            val oi = di * tr[k] - dr * ti[k]
            // the way back is the way there with the sign of the second part turned
            val s = swap[k]
            re[s] = er - oi; im[s] = -(ei + or)
        }
        turn()
        val by = 1.0 / size
        for (i in 0 until half) { x[2 * i] = re[i] * by; x[2 * i + 1] = -im[i] * by }
    }

    private fun turn() {
        val re = re; val im = im; val wr = wr; val wi = wi
        var len = 1
        while (len < half) {
            var i = 0
            while (i < half) {
                for (k in 0 until len) {
                    val a = i + k
                    val b = a + len
                    val c = wr[len + k]; val s = wi[len + k]
                    val vr = re[b] * c - im[b] * s
                    val vi = re[b] * s + im[b] * c
                    re[b] = re[a] - vr; im[b] = im[a] - vi
                    re[a] += vr; im[a] += vi
                }
                i += len * 2
            }
            len *= 2
        }
    }
}
