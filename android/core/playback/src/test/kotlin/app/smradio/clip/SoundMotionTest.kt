package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** The bars and the speakers by sounds that are known. */
class SoundMotionTest {
    @Test fun `it tells how far it is, and is broken off`() {
        val told = mutableListOf<Float>()
        SoundMotion.of(Pcm(1_000, ShortArray(20_000) { 900 })) { told += it; told.size < 2 }
        assertEquals(2, told.size)
        assertTrue(told[1] > told[0])
    }

    private val rate = 44_100
    private fun sound(sec: Int, f: (Double) -> Double): Pcm {
        val out = ShortArray(rate * sec * 2)
        for (i in 0 until rate * sec) { val v = (f(i.toDouble() / rate) * 32_000).toInt().toShort(); out[i * 2] = v; out[i * 2 + 1] = v }
        return Pcm(rate, out)
    }
    private fun tone(hz: Double, t: Double) = sin(2 * PI * hz * t)
    /** a drum twice a second */
    private fun drum(t: Double) = (t % 0.5).let { tone(55.0, it) * exp(-it * 14) }

    @Test fun `a tone lifts its own bar and not the others`() {
        val m = SoundMotion.of(sound(1) { 0.5 * tone(1_000.0, it) })
        assertEquals(30, m.frames)
        val bars = m.bars(15)
        val top = bars.indices.maxBy { bars[it] }
        // 22 bars from 40 Hz to 9 kHz, evenly by octaves
        assertEquals(13, top)
        assertTrue("$top: ${bars[top]}", bars[top] > 0.95f)
        assertTrue("far away ${bars[2]} and ${bars[20]}", bars[2] < 0.1f && bars[20] < 0.1f)
    }

    @Test fun `the speakers go out on the beat and back between the beats`() {
        val m = SoundMotion.of(sound(4) { 0.8 * drum(it) + 0.05 * tone(700.0, it) })
        val beat = (61..63).maxOf { m.bass(it) }
        assertTrue("on the beat $beat", beat > 0.8f)
        assertTrue("before the next one ${m.bass(73)}", m.bass(73) < 0.35f)
        for (f in 1 until m.frames) assertTrue("back softly", m.bass(f) >= m.bass(f - 1) * 0.79f)
    }

    @Test fun `without a bass the speakers almost stand`() {
        val m = SoundMotion.of(sound(4) { 0.6 * tone(900.0, it) * (0.6 + 0.4 * sin(it * 9)) })
        assertTrue((0 until m.frames).maxOf { m.bass(it) } < 0.1f)
    }

    @Test fun `a quiet song moves as much as a loud one`() {
        val loud = SoundMotion.of(sound(3) { 0.8 * drum(it) + 0.1 * tone(700.0, it) })
        val quiet = SoundMotion.of(sound(3) { 0.03 * (0.8 * drum(it) + 0.1 * tone(700.0, it)) })
        for (f in 10 until 80 step 7) {
            assertEquals(loud.bass(f), quiet.bass(f), 0.05f)
            for (b in 0 until SoundMotion.BARS) assertEquals("bar $b", loud.bars(f)[b], quiet.bars(f)[b], 0.1f)
        }
    }

    @Test fun `silence stands still, and so does what is after the end`() {
        val m = SoundMotion.of(Pcm.silence(rate, 1_000))
        assertEquals(0f, m.bass(10))
        assertEquals(0f, m.bars(10).max())
        assertEquals(0f, m.bass(5_000))
        assertEquals(0f, m.bars(5_000).max())
    }

    @Test fun `the small bars follow the big ones`() {
        val bars = FloatArray(SoundMotion.BARS) { if (it < 4) 1f else 0f }
        val mini = SoundMotion.mini(bars)
        assertEquals(5, mini.size)
        assertEquals(1f, mini[0])
        assertEquals(0f, mini[4])
    }
}
