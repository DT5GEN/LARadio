package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** The two disturbances of the old monitor, over two minutes of a screen drawn about fifteen times a second. */
class CrtGlitchesTest {
    private class Seen(val bands: Int, val jumps: Int, val band: Float, val jump: Float)

    private fun twoMinutes(hard: Boolean, band: Boolean, jumps: Boolean, seed: Int = 7): Seen {
        val g = CrtGlitches(hard, startNs = 0, random = Random(seed))
        var bands = 0
        var rolls = 0
        var most = 0f
        var far = 0f
        var now = 0L
        while (now < 120_000_000_000L) {
            now += g.stepMs * 1_000_000L
            val before = g.band to g.roll
            g.step(now, band, jumps)
            if (before.first == 0f && g.band > 0f) bands++
            if (before.second == 0f && g.roll != 0f) rolls++
            most = maxOf(most, g.band)
            far = maxOf(far, abs(g.roll))
        }
        return Seen(bands, rolls, most, far)
    }

    @Test fun `switched off neither of them appears in two minutes`() {
        for (hard in listOf(false, true)) for (seed in 1..20) {
            val seen = twoMinutes(hard, band = false, jumps = false, seed)
            assertEquals(0f, seen.band)
            assertEquals(0f, seen.jump)
        }
    }

    @Test fun `each has its own switch`() {
        val onlyBand = twoMinutes(hard = true, band = true, jumps = false)
        assertTrue(onlyBand.bands > 0)
        assertEquals(0f, onlyBand.jump)
        val onlyJumps = twoMinutes(hard = true, band = false, jumps = true)
        assertEquals(0f, onlyJumps.band)
        assertTrue(onlyJumps.jump in 5f..40f)
    }

    @Test fun `as before - the band every 15 to 20 seconds, the jumps only in hardcore`() {
        val full = twoMinutes(hard = false, band = true, jumps = true)
        assertTrue("${full.bands}", full.bands in 5..7)
        assertEquals(0f, full.jump)
        val hard = twoMinutes(hard = true, band = true, jumps = true)
        assertTrue("${hard.bands}", hard.bands in 8..14)
        assertTrue("${hard.jumps}", hard.jumps >= 2)
    }

    @Test fun `switched off in the middle it is gone at the next frame`() {
        val g = CrtGlitches(hard = true, startNs = 0, random = Random(3))
        var now = 0L
        while (g.band == 0f) { now += 33_000_000L; g.step(now, bandOn = true, jumpsOn = true) }
        g.step(now + 33_000_000L, bandOn = false, jumpsOn = false)
        assertEquals(0f, g.band)
        assertEquals(0f, g.roll)
        // and it does not come back at the moment it is switched on
        g.step(now + 60_000_000_000L, bandOn = false, jumpsOn = false)
        g.step(now + 60_033_000_000L, bandOn = true, jumpsOn = true)
        assertEquals(0f, g.band)
    }
}
