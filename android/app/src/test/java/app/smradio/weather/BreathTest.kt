package app.smradio.weather

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

/** Breathing on the glass: a breath is loud, noisy sound (not a tone or music); it fogs a spot that dries up. */
class BreathTest {
    private val n = BreathSignal.FRAME

    private fun noise(amp: Double, seed: Long = 1) = Random(seed).let { r -> ShortArray(n) { (r.nextGaussian() * amp).toInt().coerceIn(-32768, 32767).toShort() } }
    private fun tone(amp: Double, hz: Double) = ShortArray(n) { (sin(2 * PI * hz * it / BreathSignal.RATE) * amp).toInt().toShort() }

    @Test fun `silence is not a breath`() = assertFalse(BreathSignal.isBreath(noise(30.0)))

    @Test fun `a loud rush of air is a breath`() = assertTrue(BreathSignal.isBreath(noise(6000.0)))

    @Test fun `a rush of air rumbling in the microphone (mostly low, noisy) is a breath`() {
        var acc = 0.0
        val r = Random(2)
        val raw = DoubleArray(n) { acc = 0.97 * acc + r.nextGaussian() * 1000; acc }
        val k = 6000 / kotlin.math.sqrt(raw.sumOf { it * it } / n)
        assertTrue(BreathSignal.isBreath(ShortArray(n) { (raw[it] * k).toInt().coerceIn(-32768, 32767).toShort() }))
    }

    @Test fun `a loud bass tone is not a breath`() = assertFalse(BreathSignal.isBreath(tone(12000.0, 80.0)))

    @Test fun `a loud tone or chord is not a breath`() {
        assertFalse(BreathSignal.isBreath(tone(12000.0, 440.0)))
        val chord = ShortArray(n) { (tone(5000.0, 220.0)[it] + tone(4000.0, 330.0)[it] + tone(3000.0, 554.0)[it]).toShort() }
        assertFalse(BreathSignal.isBreath(chord))
    }

    @Test fun `breathing fogs a spot that grows, then dries up in a few seconds`() {
        val f = BreathFog()
        assertFalse(f.visible)
        repeat(10) { f.step(100L, breathing = true) }
        val after1s = f.level
        assertTrue(f.visible && after1s > 0.3f)
        repeat(10) { f.step(100L, breathing = true) }
        assertTrue(f.level > after1s && f.radius > 0.2f)
        repeat((BreathFog.DRY_MS / 100 + 1).toInt()) { f.step(100L, breathing = false) }
        assertFalse(f.visible)
    }
}
