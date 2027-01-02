package app.smradio.playback.dsp

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bars show the sound as it is: one scale for every song, beats where they are, nothing stuck at the top. */
class BandMeterTest {
    private val rate = 44_100
    /** as loud as songs on the air are on average */
    private val usual = 10.0.pow(MeterScale.USUAL_DB / 20.0)

    /** the lit segments out of eight, every ten milliseconds, each band in a row */
    private fun lit(sound: DoubleArray, eq: FloatArray? = null, rate: Int = this.rate): List<IntArray> {
        val trail = LevelTrail()
        val loudness = Loudness(rate)
        val meter = BandMeter(rate, trail)
        val chain = eq?.let { EqChain(1, rate).apply { set(it) } }
        val frame = DoubleArray(1)
        val rows = ArrayList<IntArray>()
        val into = FloatArray(MeterScale.BANDS)
        meter.at(0)
        var seen = 0L
        for ((i, x) in sound.withIndex()) {
            loudness.add(x)
            frame[0] = x
            chain?.process(frame)
            meter.add(frame[0], loudness.gainDb)
            // half a second behind, as the speaker is
            val now = i * 1_000_000L / rate - 500_000
            if (now - seen >= 10_000) {
                into.fill(MeterScale.NOTHING)
                trail.loudest(seen, now, into)
                rows += IntArray(into.size) { MeterScale.lit(into[it], 8) }
                seen = now
            }
        }
        return rows
    }

    private fun DoubleArray.asLoudAs(rms: Double): DoubleArray { val by = rms / sqrt(sumOf { it * it } / size); return DoubleArray(size) { this[it] * by } }

    private fun pink(seconds: Int): DoubleArray {
        val random = Random(7)
        val b = DoubleArray(7)
        return DoubleArray(seconds * rate) {
            val w = random.nextDouble(-1.0, 1.0)
            b[0] = 0.99886 * b[0] + w * 0.0555179; b[1] = 0.99332 * b[1] + w * 0.0750759; b[2] = 0.96900 * b[2] + w * 0.1538520
            b[3] = 0.86650 * b[3] + w * 0.3104856; b[4] = 0.55000 * b[4] + w * 0.5329522; b[5] = -0.7616 * b[5] - w * 0.0168980
            val out = b.sum() + w * 0.5362
            b[6] = w * 0.115926
            out
        }.asLoudAs(usual)
    }

    /** a kick of [hz] every half a second, hats that do not stop */
    private fun beats(seconds: Int, hz: Double = 50.0): DoubleArray {
        val random = Random(3)
        var before = 0.0
        return DoubleArray(seconds * rate) {
            val t = it.toDouble() / rate
            val since = t % 0.5
            val noise = random.nextDouble(-1.0, 1.0)
            val hat = (noise - before) * 0.03
            before = noise
            0.6 * sin(2 * PI * hz * since) * minOf(1.0, since / 0.004) * exp(-since / 0.08) + hat
        }
    }

    private fun average(rows: List<IntArray>, band: Int) = rows.map { it[band] }.average()

    @Test fun `a noise of the usual loudness lights three or four segments in every band`() {
        val rows = lit(pink(8)).drop(200)
        for (b in 0 until MeterScale.BANDS) assertTrue("band $b: ${average(rows, b)}", average(rows, b) in 2.6..4.6)
    }

    @Test fun `a tone of 50 Hz lights its band and no more than the ones beside it`() {
        val rows = lit(DoubleArray(4 * rate) { 0.3 * sin(2 * PI * 50 * it / rate) }).drop(150)
        assertTrue(average(rows, 0) >= 6)
        for (b in 2 until MeterScale.BANDS) assertTrue("band $b: ${average(rows, b)}", average(rows, b) < average(rows, 0) - 3)
        for (b in 3 until MeterScale.BANDS) assertEquals("band $b", 0.0, average(rows, b), 0.0)
    }

    @Test fun `the bass rises as many times as there are beats, the hats stay`() {
        val rows = lit(beats(7)).drop(200).take(400) // four seconds
        fun rises(band: Int): Int {
            var n = 0
            var low = false
            val most = rows.maxOf { it[band] }
            for (r in rows) { if (r[band] <= most - 4) low = true; if (low && r[band] >= most - 1) { n++; low = false } }
            return n
        }
        assertTrue("${rises(0)}", rises(0) in 7..8)
        val hats = rows.map { it[14] }
        assertTrue("${hats.min()}..${hats.max()}", hats.max() - hats.min() <= 2)
    }

    @Test fun `a beat is where it is heard`() {
        // silence, then a beat exactly at the first second
        for (hz in listOf(50.0, 120.0, 1_000.0, 8_000.0)) {
            val rows = lit(DoubleArray(3 * rate) { val t = it.toDouble() / rate - 1; if (t < 0) 0.0 else 0.5 * sin(2 * PI * hz * t) })
            val band = (0 until MeterScale.BANDS).maxBy { b -> rows.takeLast(30).sumOf { it[b] } }
            val whole = rows.last()[band]
            val at = rows.indexOfFirst { it[band] >= whole - 1 } * 10
            assertTrue("$hz Hz: $at ms", at in 960..1_040)
        }
    }

    @Test fun `a loud pressed song hardly ever reaches the top`() {
        val kick = beats(10)
        val noise = pink(10)
        val song = DoubleArray(kick.size) { tanh(2.2 * (kick[it] * 0.7 + noise[it] * 1.4 + 0.15 * sin(2 * PI * 220 * it / rate))) * 0.97 }
        val rows = lit(song).drop(100)
        assertTrue(rows.sumOf { r -> r.count { it == 8 } } < rows.size * MeterScale.BANDS * 0.02)
        assertTrue("it dances", rows.maxOf { it[0] } >= 5)
    }

    @Test fun `the equalizer is seen`() {
        val sound = pink(6)
        // where the first fader works in full: it stands at 160 Hz. The equalizer keeps the volume, so a raised bass also lowers the rest
        fun bass(eq: FloatArray?): Double { val rows = lit(sound, eq).drop(200); return (average(rows, 0) + average(rows, 1)) / 2 - average(rows, 10) }
        val up = bass(floatArrayOf(6f, 0f, 0f, 0f, 0f)) - bass(null)
        val down = bass(null) - bass(floatArrayOf(-6f, 0f, 0f, 0f, 0f))
        assertTrue("up $up, down $down", up in 1.0..3.0 && down in 1.0..3.0)
    }

    @Test fun `silence lights nothing`() = assertTrue(lit(DoubleArray(2 * rate)).all { r -> r.all { it == 0 } })

    @Test fun `a sound of few samples works as well`() {
        for (few in listOf(8_000, 22_050, 48_000)) {
            val rows = lit(DoubleArray(few * 2) { 0.3 * sin(2 * PI * 300 * it / few) }, rate = few)
            assertTrue("$few", rows.last().max() >= 5)
        }
    }

    @Test fun `quiet and loud stations come closer, not further than six decibels`() {
        fun gain(db: Double, seconds: Int = 20): Float {
            val noise = pink(1).asLoudAs(10.0.pow(db / 20))
            return Loudness(rate).apply { repeat(seconds) { noise.forEach(::add) } }.gainDb
        }
        assertEquals(0f, gain(MeterScale.USUAL_DB.toDouble()), 0.5f)
        assertEquals(4f, gain(MeterScale.USUAL_DB - 4.0), 0.5f)
        assertEquals(6f, gain(MeterScale.USUAL_DB - 20.0), 0f)
        assertEquals(-4f, gain(MeterScale.USUAL_DB + 4.0), 0.5f)
        assertEquals("at once at the start of a station", 4f, gain(MeterScale.USUAL_DB - 4.0, 1), 1f)
        assertEquals("nothing is known of silence", 0f, Loudness(rate).apply { repeat(rate) { add(0.0) } }.gainDb, 0f)
    }

    @Test fun `a quiet place of a song stays low, a station that went quiet is found in the end`() {
        val noise = pink(1)
        val quiet = DoubleArray(noise.size) { noise[it] * 0.1 }
        val loudness = Loudness(rate)
        repeat(20) { noise.forEach(loudness::add) }
        repeat(5) { quiet.forEach(loudness::add) }
        assertTrue("${loudness.gainDb}", loudness.gainDb < 1.5f)
        repeat(300) { quiet.forEach(loudness::add) }
        assertEquals(6f, loudness.gainDb, 0f)
    }

    @Test fun `too loud after the equalizer lights the top of the loudest band at any volume`() {
        val trail = LevelTrail()
        val meter = BandMeter(rate, trail)
        meter.at(0)
        for (i in 0 until rate) meter.add(0.3 * sin(2 * PI * 100 * i / rate), 0f, over = i % 441 == 7)
        val into = FloatArray(MeterScale.BANDS) { MeterScale.NOTHING }
        trail.loudest(300_000, 600_000, into)
        assertEquals(listOf(8), into.map { MeterScale.lit(it + MeterScale.volumeDb(1, 15), 8) }.filter { it == 8 })
    }
}
