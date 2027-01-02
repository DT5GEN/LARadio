package app.smradio.playback.dsp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** The whole equalizer measured on noise, as a listener's meter would: what each part of the sound gains and loses. */
class EqChainTest {
    private val rates = listOf(22_050, 24_000, 44_100, 48_000)

    /** Pink noise, the same every time: like music, each octave as strong as the next. */
    private fun pink(rate: Int, seconds: Double, level: Double): DoubleArray {
        val r = Random(7)
        val b = DoubleArray(7)
        val out = DoubleArray((rate * seconds).toInt()) {
            val w = r.nextDouble() * 2 - 1
            b[0] = 0.99886 * b[0] + w * 0.0555179
            b[1] = 0.99332 * b[1] + w * 0.0750759
            b[2] = 0.96900 * b[2] + w * 0.1538520
            b[3] = 0.86650 * b[3] + w * 0.3104856
            b[4] = 0.55000 * b[4] + w * 0.5329522
            b[5] = -0.7616 * b[5] - w * 0.0168980
            val y = b.sum() + w * 0.5362
            b[6] = w * 0.115926
            y
        }
        val rms = Math.sqrt(out.sumOf { it * it } / out.size)
        return DoubleArray(out.size) { out[it] * level / rms }
    }

    private fun run(chain: EqChain, x: DoubleArray, channels: Int = 1): DoubleArray {
        val frame = DoubleArray(channels)
        return DoubleArray(x.size) { i -> frame.fill(x[i]); chain.process(frame); frame[channels - 1] }
    }

    /** Power around [hz] (a third of an octave), by a handful of single-frequency meters over the second half. */
    private fun levelDb(x: DoubleArray, hz: Double, rate: Int): Double {
        val block = rate / 5
        var sum = 0.0
        for (k in -4..4) {
            val f = hz * 2.0.pow(k / 24.0)
            val c = 2 * cos(2 * PI * f / rate)
            var from = x.size / 2
            while (from + block <= x.size) {
                var s1 = 0.0
                var s2 = 0.0
                for (i in from until from + block) { val s = x[i] + c * s1 - s2; s2 = s1; s1 = s }
                sum += s1 * s1 + s2 * s2 - c * s1 * s2
                from += block
            }
        }
        return 10 * log10(sum)
    }

    private fun gains(rate: Int, g: List<Float>, channels: Int, at: List<Double>): List<Double> {
        val x = pink(rate, 2.0, 0.05)
        val y = run(EqChain(channels, rate).apply { set(g.toFloatArray()) }, x, channels)
        return at.map { levelDb(y, it, rate) - levelDb(x, it, rate) }
    }

    @Test fun `each fader is heard at every sample rate, mono and stereo`() {
        // where the band should be loudest and a place far from it
        val far = listOf(100.0 to 3_000.0, 400.0 to 6_500.0, 1_100.0 to 100.0, 3_000.0 to 150.0, 8_500.0 to 500.0)
        for (rate in rates) for (channels in 1..2) far.forEachIndexed { i, (near, away) ->
            val g = List(5) { if (it == i) 12f else 0f }
            val (a, b) = gains(rate, g, channels, listOf(near, away))
            assertTrue("band $i at $rate Hz, $channels ch: $a against $b", a - b > 8.5)
        }
    }

    @Test fun `every preset but the flat one changes what is heard by four decibels and more`() {
        val heard = listOf(200.0, 400.0, 800.0, 1_600.0, 3_200.0, 6_000.0, 8_000.0)
        for (rate in rates) for (p in EqPreset.entries) {
            val g = gains(rate, p.gains, 1, heard)
            val spread = g.max() - g.min()
            if (p == EqPreset.FLAT) assertEquals(0.0, spread, 0.0) else assertTrue("$p at $rate Hz: $spread", spread >= 4.0)
        }
    }

    /** A loud station of today: the noise of a full mix, a kick twice a second, everything pressed to the ceiling. */
    private fun loudAir(rate: Int): DoubleArray {
        val mix = pink(rate, 8.0, 0.22)
        return DoubleArray(mix.size) { i ->
            val t = (i % (rate / 2)) / rate.toDouble()
            (mix[i] + 0.9 * exp(-t * 14) * sin(2 * PI * 62 * t)).let { if (abs(it) > 0.98) 0.98 * (it / abs(it)) else it }
        }
    }

    /** How loud it is to the ear: the deep bass counts little. */
    private fun loudness(x: DoubleArray, rate: Int): Double {
        val hp = 1 - exp(-2 * PI * 120 / rate)
        var low = 0.0
        var sum = 0.0
        for (i in x.indices) { low += (x[i] - low) * hp; if (i > x.size / 4) sum += (x[i] - low) * (x[i] - low) }
        return 10 * log10(sum)
    }

    @Test fun `on a loud station no preset gets quieter in a way that is noticed, or louder than the ceiling`() {
        for (rate in listOf(24_000, 44_100)) {
            val x = loudAir(rate)
            for (p in EqPreset.entries) {
                val y = run(EqChain(1, rate).apply { set(p.gains.toFloatArray()) }, x)
                val change = loudness(y, rate) - loudness(x, rate)
                assertTrue("$p at $rate Hz: $change dB", change > -2.0 && change < 3.0)
                assertTrue("$p: ${y.maxOf { abs(it) }}", y.all { abs(it) <= 1.0 })
            }
        }
    }

    @Test fun `the bass does not pump the music - the limiter holds between the beats`() {
        for (p in listOf(EqPreset.MORE_BASS, EqPreset.CAR)) {
            val rate = 44_100
            val chain = EqChain(1, rate).apply { set(p.gains.toFloatArray()) }
            val frame = DoubleArray(1)
            var least = 0.0
            var most = -100.0
            loudAir(rate).forEachIndexed { i, v ->
                frame[0] = v
                chain.process(frame)
                if (i > 3 * rate) { least = minOf(least, chain.limiterDb); most = maxOf(most, chain.limiterDb) }
            }
            assertTrue("$p: from $least to $most dB", most - least < 1.5)
        }
    }

    /** The size of the tone of [hz] in the last second of [x]; whole hertz only. */
    private fun tone(x: DoubleArray, hz: Int, rate: Int): Double {
        var re = 0.0
        var im = 0.0
        for (i in 0 until rate) { val v = x[x.size - rate + i]; val w = 2 * PI * hz * i / rate; re += v * cos(w); im += v * sin(w) }
        return 2 * Math.hypot(re, im) / rate
    }

    /** All presets, and every fader at the top. */
    private val sounds = EqPreset.entries.filter { it != EqPreset.FLAT }.associate { it.name to it.gains } + ("ALL +12" to List(5) { 12f })

    @Test fun `a loud bass stays clean - and so does the voice over it`() {
        for (rate in rates) for ((name, g) in sounds) {
            fun play(bass: Double, voice: Double): DoubleArray {
                val x = DoubleArray(rate * 3) { i -> bass * sin(2 * PI * 80 * i / rate) + voice * sin(2 * PI * 1_500 * i / rate) }
                return run(EqChain(1, rate).apply { set(g.toFloatArray()) }, x)
            }
            val alone = play(0.99, 0.0)
            val bass = Math.sqrt((2..12).sumOf { tone(alone, 80 * it, rate).pow(2) }) / tone(alone, 80, rate)
            assertTrue("$name at $rate Hz, the bass: ${bass * 100} %", bass <= 0.03)
            val both = play(0.8, 0.2)
            val sides = (1..10).flatMap { listOf(1_500 - 80 * it, 1_500 + 80 * it) }
            val voice = Math.sqrt(sides.sumOf { tone(both, it, rate).pow(2) }) / tone(both, 1_500, rate)
            assertTrue("$name at $rate Hz, the voice: ${voice * 100} %", voice <= 0.05)
        }
    }

    @Test fun `on a loud station more bass does not push the voice down, and is still more bass`() {
        for (rate in rates) {
            val x = loudAir(rate)
            val y = run(EqChain(1, rate).apply { set(EqPreset.MORE_BASS.gains.toFloatArray()) }, x)
            fun change(hz: Double) = levelDb(y, hz, rate) - levelDb(x, hz, rate)
            assertTrue("$rate Hz, 1 kHz: ${change(1_000.0)} dB", change(1_000.0) >= -3.0)
            assertTrue("$rate Hz, bass over the voice: ${change(100.0) - change(1_000.0)} dB", change(100.0) - change(1_000.0) >= 2.0)
        }
    }

    @Test fun `what is taken away stays away on a loud station`() {
        for (rate in rates) for (p in listOf(EqPreset.LESS_BASS, EqPreset.VOICE)) {
            val x = loudAir(rate)
            val y = run(EqChain(1, rate).apply { set(p.gains.toFloatArray()) }, x)
            val bass = levelDb(y, 100.0, rate) - levelDb(x, 100.0, rate)
            val voice = levelDb(y, 1_000.0, rate) - levelDb(x, 1_000.0, rate)
            assertTrue("$p at $rate Hz: $bass against $voice", bass - voice < -6)
        }
    }

    @Test fun `with every fader at zero the sound is the same to the last bit`() {
        val x = loudAir(44_100)
        val chain = EqChain(1, 44_100)
        assertTrue(chain.flat)
        assertArrayEquals(x, run(chain, x), 0.0)
    }

    @Test fun `the presets keep to the scale of the faders`() {
        for (p in EqPreset.entries) {
            assertEquals(EQ_BANDS.size, p.gains.size)
            assertTrue(p.gains.all { abs(it) <= 12f })
        }
        assertEquals("different sounds", EqPreset.entries.size, EqPreset.entries.map { it.gains }.toSet().size)
    }

    @Test fun `it says when there is no room for what the faders ask`() {
        fun full(loud: Double): Boolean {
            val chain = EqChain(1, 44_100).apply { set(floatArrayOf(12f, 0f, 0f, 0f, 0f)) }
            val frame = DoubleArray(1)
            return (0 until 44_100).any { frame[0] = loud * kotlin.math.sin(2 * Math.PI * 80 * it / 44_100); chain.process(frame); chain.full }
        }
        assertEquals(false, full(0.1))
        assertEquals(true, full(0.95))
    }
}
