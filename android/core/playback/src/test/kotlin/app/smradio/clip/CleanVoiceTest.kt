package app.smradio.clip

import java.nio.ShortBuffer
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The song out of the loudspeaker is taken out of what the microphone heard (D-251): made up sounds, the same every time. */
class CleanVoiceTest {
    private val rate = 44_100
    private val BANDS = listOf(40..150, 150..500, 500..2_000, 2_000..6_000, 6_000..14_000)

    @Test fun `there and back again, and the same as counted by hand`() {
        val random = Random(3)
        val x = DoubleArray(64) { random.nextDouble() - 0.5 }
        val w = Waves(64)
        val re = DoubleArray(33); val im = DoubleArray(33)
        w.forward(x, re, im)
        for (k in 0..32) {
            var r = 0.0; var i = 0.0
            for (n in 0 until 64) { r += x[n] * kotlin.math.cos(2 * PI * k * n / 64); i -= x[n] * sin(2 * PI * k * n / 64) }
            assertEquals("$k", r, re[k], 1e-9); assertEquals("$k", i, im[k], 1e-9)
        }
        val back = DoubleArray(64)
        w.inverse(re, im, back)
        for (n in x.indices) assertEquals(x[n], back[n], 1e-9)
    }

    @Test fun `the pace of the clocks is found to a millionth, also under a voice`() {
        for ((ppm, seconds) in listOf(0.0 to 18, 20.0 to 18, -80.0 to 18, 20.0 to 60)) {
            val s = Scene(seconds, ppm, voiceDb = 0.0)
            val p = SongPace.find(s.played, s.mic, rate, guess = s.delay - 700.0) { true }!!
            assertEquals("$ppm in $seconds s", ppm, p.pace * 1e6, 1.0)
            assertEquals("$ppm in $seconds s: where it begins", s.delay, p.delay, 3.0)
        }
    }

    @Test fun `the song is weaker by twenty decibels, the voice stays`() {
        val s = Scene(18, 20.0, voiceDb = -10.0)
        val c = s.clean()
        assertTrue("found", c.found)
        assertTrue("in the pauses ${s.pauses(c)}", s.pauses(c) >= 20)
        assertTrue("it knows that itself: ${c.lessDb}", c.lessDb >= 15)
        assertEquals("the voice is as loud as before", 0.0, s.voiceKept(c), 1.0)
        assertEquals("every fiftieth of a second it is known how loud the song was", 18 * 50, c.left!!.size)
        assertTrue("and clean, the dirt is far below: ${s.dirt(c)}", s.dirt(c) >= 10)
    }

    @Test fun `under the words the song keeps its lows and highs, the voice has none of its own`() {
        // filmed with the slider at a third, and the loudspeaker is not a good one
        val slider = VolumeLine.gain(0.3f).toDouble()
        val s = Scene(18, 20.0, voiceDb = -3.0, bent = 0.6, hiss = 0.0, slider = { slider })
        val c = s.clean()
        val rate = this.rate
        fun placed(of: ShortBuffer, left: FloatArray?) = VoiceTake.placed(of, rate, 0, 18_000_000, 18 * rate, left)
        val voice = placed(c.samples, c.left)
        val worst = s.underWords(voice).map { (dirt, song) -> dirt - song }
        // quieter while I speak: by 4, 9 and 15 decibels
        for (under in listOf(0.75f, 0.55f, 0.35f)) {
            val by = worst.map { it - 20 * log10(VolumeLine.gain(under).toDouble()) }
            assertTrue("$under: the lows and the highs are those of the song: $by", by[0] <= -10 && by[4] <= -10)
            // close to the tones of the voice itself nothing can be taken away, there the voice covers it
            if (under >= 0.55f) assertTrue("$under: nowhere more of it than of the song: $by", by.all { it <= 0 })
        }
        assertEquals("the voice is as loud as before", 0.0, s.voiceKept(c), 1.0)
    }

    @Test fun `a loudspeaker that distorts`() {
        val s = Scene(18, 20.0, voiceDb = -10.0, bent = 0.6)
        val c = s.clean()
        assertTrue("in the pauses ${s.pauses(c)}", s.pauses(c) >= 18)
        assertEquals(0.0, s.voiceKept(c), 1.0)
    }

    @Test fun `the slider was moved while it was filmed`() {
        val s = Scene(18, 20.0, voiceDb = -5.0, slider = { t -> if (t < 6) 1.0 else if (t < 9) 1 - (t - 6) / 4 else 0.25 + ((t - 9) / 6).coerceAtMost(0.7) })
        val c = s.clean()
        assertTrue("in the pauses ${s.pauses(c)}", s.pauses(c) >= 18)
        assertEquals(0.0, s.voiceKept(c), 1.0)
    }

    @Test fun `after the silence before the song it is learnt as well`() {
        val random = Random(5)
        val lead = rate * 85 / 100
        val played = ShortArray(rate * 9) { if (it < lead) 0 else (random.nextGaussian() * 4_000).toInt().toShort() }
        // the quieter the room, the surer it was of the very first sound
        for (room in listOf(0, 20)) {
            val mic = ShortArray(rate * 9) { ((if (it < 500) 0 else played[it - 500] / 2) + if (room > 0) random.nextInt(-room, room) else 0).toShort() }
            val c = CleanVoice.of(ShortBuffer.wrap(played), ShortBuffer.wrap(mic), rate, 0.0)!!
            var a = 1.0; var b = 1.0
            for (i in lead + rate / 2 until rate * 3) { val m = mic[i].toDouble(); a += m * m; val o = c.samples.get(i).toDouble(); b += o * o }
            assertTrue("room $room: ${10 * log10(a / b)} at the beginning, ${c.lessDb} in all", 10 * log10(a / b) >= 25 && c.lessDb >= 25)
        }
    }

    @Test fun `less than two seconds, and half of them silence`() {
        val random = Random(5)
        val lead = rate * 85 / 100
        val n = rate * 19 / 10
        val played = ShortArray(n) { if (it < lead) 0 else (random.nextGaussian() * 4_000).toInt().toShort() }
        val mic = ShortArray(n) { ((if (it < 500) 0 else played[it - 500] / 2) + random.nextInt(-20, 20)).toShort() }
        val c = CleanVoice.of(ShortBuffer.wrap(played), ShortBuffer.wrap(mic), rate, 0.0)!!
        assertTrue("found", c.found)
        assertEquals(500.0, c.paced!!.delay, 3.0)
        assertTrue("${c.lessDb}", c.lessDb >= 15)
    }

    @Test fun `a voice without the song is not touched`() {
        val s = Scene(12, 0.0, voiceDb = 0.0, echo = 0.0)
        val c = s.clean()
        assertFalse(c.found)
        assertSame(s.mic, c.samples)
    }

    @Test fun `silence, nothing, three seconds`() {
        val quiet = ShortBuffer.allocate(rate * 5)
        assertFalse(CleanVoice.of(quiet, quiet, rate, 0.0)!!.found)
        assertFalse(CleanVoice.of(ShortBuffer.allocate(0), ShortBuffer.allocate(0), rate, 0.0)!!.found)
        val s = Scene(3, 20.0, voiceDb = -10.0, speaks = false)
        val c = s.clean()
        assertTrue(c.found)
        assertTrue("in the pauses ${s.pauses(c)}", s.pauses(c) >= 12)
    }

    @Test fun `given up in the middle`() {
        val s = Scene(8, 0.0, voiceDb = 0.0)
        var asked = 0
        assertNull(CleanVoice.of(s.played, s.mic, rate, s.delay) { ++asked < 20 })
    }

    @Test fun `long ones are not held in the memory, and it is told how far it is`() {
        val memory = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val id = Thread.currentThread().id
        val told = ArrayList<Float>()
        fun used(seconds: Int): Long {
            val s = Scene(seconds, 20.0, voiceDb = -10.0)
            var onDisk = 0L
            var room = 0L
            told.clear()
            val before = memory.getThreadAllocatedBytes(id)
            val c = CleanVoice.of(s.played, s.mic, rate, s.delay, SoundRoom { n -> val m = memory.getThreadAllocatedBytes(id); ShortBuffer.allocate(n).also { onDisk += n; room += memory.getThreadAllocatedBytes(id) - m } }) { told += it; true }!!
            assertTrue("found", c.found)
            assertTrue("the rest on the disk", onDisk <= s.mic.limit() * 3L)
            return memory.getThreadAllocatedBytes(id) - before - room
        }
        used(8)
        val short = used(20)
        val long = used(60)
        assertTrue("$short bytes for 20 s, $long for 60: forty seconds are ${rate * 40 * 8L}", long - short < rate * 40 * 8L)
        assertEquals(told.sorted(), told)
        assertEquals(1f, told.last(), 0.01f)
        assertTrue("told often", told.size > 100)
    }

    /**
     * A made up song from a loudspeaker in a room, and a voice over it. [ppm]: the microphone counts so many millionths
     * faster along the song. [voiceDb]: the voice beside the song.
     */
    private inner class Scene(val seconds: Int, ppm: Double, voiceDb: Double, bent: Double = 0.0, echo: Double = 0.3, speaks: Boolean = true, private val hiss: Double = 0.05, slider: (Double) -> Double = { 1.0 }) {
        private val n = seconds * rate
        val delay = 1_234.0
        val played: ShortBuffer
        val mic: ShortBuffer
        private val song = DoubleArray(n)
        private val voice = DoubleArray(n)

        init {
            val random = Random(1)
            val out = music(random)
            for (i in 0 until n) out[i] *= slider(i / rate.toDouble())
            played = shorts(out)
            var low = 0.0
            val part = exp(-2 * PI * 250 / rate)
            val told = DoubleArray(n) { val v = if (bent > 0) tanh(bent * out[it]) / bent else out[it]; low = low * part + v * (1 - part); v - low }
            // a few dozen echoes are enough for a room
            val places = IntArray(60) { if (it == 0) 0 else 20 + random.nextInt(rate / 4) }
            val loud = DoubleArray(60) { if (it == 0) 1.0 else random.nextGaussian() * 0.25 * exp(-6.9 * places[it] / (rate * 0.25)) }
            val heard = DoubleArray(n)
            for (p in places.indices) for (i in places[p] until n) heard[i] += told[i - places[p]] * loud[p]
            // the exact curve through the samples, not a straight line between them
            val turnC = DoubleArray(64) { kotlin.math.cos(PI * it / 33) }
            val turnS = DoubleArray(64) { sin(PI * it / 33) }
            for (i in 0 until n) {
                val x = i - delay - ppm * 1e-6 * i
                val a = kotlin.math.floor(x).toInt()
                if (a < 40 || a > n - 40) continue
                var sum = 0.0
                val d0 = x - a + 31
                val whole = abs(x - a) < 1e-9
                var wave = if (whole) 0.0 else sin(PI * d0) / PI
                val c0 = kotlin.math.cos(PI * d0 / 33); val s0 = sin(PI * d0 / 33)
                for (j in 0 until 64) { sum += heard[a - 31 + j] * wave / (d0 - j) * (0.5 + 0.5 * (c0 * turnC[j] + s0 * turnS[j])); wave = -wave }
                song[i] = if (whole) heard[a] else sum
            }
            scale(song, echo)
            if (speaks) { speech(random); scale(voice, (if (echo > 0) power(song) else 0.1) * Math.pow(10.0, voiceDb / 20) / power(voice)) }
            val all = DoubleArray(n) { song[it] + voice[it] + random.nextGaussian() * 3e-4 }
            mic = shorts(all)
        }

        fun clean() = CleanVoice.of(played, mic, rate, delay + 300)!!

        /** How much weaker the song is where nobody speaks. */
        fun pauses(c: Cleaned): Double {
            var a = 0.0; var b = 0.0
            for (i in rate until n - rate / 2) if (quietAt(i)) { a += song[i] * song[i]; val o = c.samples.get(i) / 32768.0; b += o * o }
            return 10 * log10(a / b)
        }

        /** How loud the voice itself still is: what of it is in the result. */
        fun voiceKept(c: Cleaned): Double {
            var a = 0.0; var b = 0.0
            for (i in rate until n - rate / 2) { a += voice[i] * voice[i]; b += voice[i] * c.samples.get(i) / 32768.0 }
            return 20 * log10(b / a)
        }

        fun dirt(c: Cleaned): Double {
            var a = 0.0; var b = 0.0
            for (i in rate until n - rate / 2) { a += voice[i] * voice[i]; val d = c.samples.get(i) / 32768.0 - voice[i]; b += d * d }
            return 10 * log10(a / b)
        }

        /** By [BANDS], in decibels, only while somebody speaks and only where the voice has nothing: how loud [placed] is there, and how loud the song. */
        fun underWords(placed: Pcm): List<Pair<Double, Double>> {
            val x = DoubleArray(n)
            var filled = 0
            placed.bites { b, count -> for (i in 0 until count) x[filled + i] = b[i * 2] / 32768.0; filled += count }
            val size = 4_096
            val waves = Waves(size)
            val f = size / 2 + 1
            val dirt = DoubleArray(BANDS.size) { 1e-12 }; val clean = DoubleArray(BANDS.size) { 1e-12 }
            val a = DoubleArray(size)
            fun look(at: Int, of: (Int) -> Double): DoubleArray {
                val re = DoubleArray(f); val im = DoubleArray(f)
                for (i in 0 until size) a[i] = of(at + i) * (0.5 - 0.5 * kotlin.math.cos(2 * PI * i / size))
                waves.forward(a, re, im)
                return DoubleArray(f) { re[it] * re[it] + im[it] * im[it] }
            }
            for (at in rate until n - rate step size / 2) {
                if ((at until at + size step 256).any { quietAt(it) } || (at until at + size).sumOf { voice[it] * voice[it] } < size * 1e-5) continue
                val v = look(at) { voice[it] }; val o = look(at) { x[it] }; val s = look(at) { played.get(it) / 32768.0 }
                val top = v.max() * 1e-4
                for ((b, band) in BANDS.withIndex()) for (k in band.first * size / rate until band.last * size / rate) if (v[k] < top) { dirt[b] += o[k]; clean[b] += s[k] }
            }
            return BANDS.indices.map { 10 * log10(dirt[it]) to 10 * log10(clean[it]) }
        }

        private fun quietAt(i: Int) = i / (rate / 2) % 6 >= 4

        private fun power(x: DoubleArray) = sqrt(x.sumOf { it * it } / x.size)
        private fun scale(x: DoubleArray, by: Double) { for (i in x.indices) x[i] *= by }
        private fun shorts(x: DoubleArray) = ShortBuffer.wrap(ShortArray(x.size) { (x[it] * 32768).toInt().coerceIn(-32768, 32767).toShort() })

        private fun music(random: Random): DoubleArray {
            val x = DoubleArray(n)
            val beat = rate / 2
            val chords = arrayOf(intArrayOf(110, 220, 277, 330), intArrayOf(98, 196, 247, 294), intArrayOf(147, 220, 294, 370), intArrayOf(123, 185, 247, 294))
            for (b in 0 until seconds * 2) {
                val s = b * beat
                val len = minOf(beat * 2, n - s)
                for (f in chords[b / 4 % 4]) for (h in 1..8) {
                    val phase = random.nextDouble() * 6
                    val w = 2 * PI * f * h / rate
                    for (i in 0 until len) x[s + i] += sin(w * i + phase) * exp(-i * (2 + h / 2.0) / rate) / h * 0.3
                }
                for (i in 0 until len) {
                    val t = i / rate.toDouble()
                    if (b % 2 == 0) x[s + i] += sin(2 * PI * (50 * t + 8 * (1 - exp(-t * 30)))) * exp(-t * 9) * 1.2
                    else x[s + i] += random.nextGaussian() * exp(-t * 18) * 0.6
                }
                for (k in listOf(0, beat / 2)) { var last = 0.0; for (i in 0 until minOf(3_000, n - s - k)) { val r = random.nextGaussian(); x[s + k + i] += (r - last) * exp(-i / 600.0) * 0.2; last = r } }
            }
            val top = x.maxOf { abs(it) }
            scale(x, 0.8 / top)
            return x
        }

        /** Two seconds of syllables, a second of silence. */
        private fun speech(random: Random) {
            var turn = 0.0
            val shape = DoubleArray(25)
            for (i in 0 until n) {
                val t = i / rate.toDouble()
                turn += (150 + 40 * sin(2 * PI * 0.7 * t)) / rate
                if (quietAt(i)) continue
                val inside = (i % (rate * 3)) / (rate * 2.0)
                val syllable = max(0.0, sin(2 * PI * 2.0 * t)) * minOf(1.0, inside * 20, (1 - inside) * 20)
                if (i % 64 == 0) {
                    val first = 500 + 250 * sin(2 * PI * 1.3 * t)
                    for (h in 1..24) { val f = h * 150.0; shape[h] = exp(-((f - first) / 200).let { it * it }) + 0.4 * exp(-((f - 1_800) / 400).let { it * it }) + 0.05 }
                }
                var v = 0.0
                val twice = 2 * kotlin.math.cos(2 * PI * turn)
                var back = 0.0
                var now = sin(2 * PI * turn)
                for (h in 1..24) { v += now * shape[h]; val next = twice * now - back; back = now; now = next }
                voice[i] = (v + random.nextGaussian() * hiss) * syllable
            }
        }
    }
}
