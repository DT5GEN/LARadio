package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The radio position comes in jumpy (network bursts against a buffer size read once a second): the lyrics clock
 * must run smoothly forward and still follow real changes (a new song, a pause).
 */
class SmoothClockTest {
    @Test fun `the first value passes through`() = assertEquals(5_000L, SmoothClock().update(5_000, 0, playing = true))

    @Test fun `noisy input never goes backwards while playing`() {
        val c = SmoothClock()
        var last = -1L
        val noise = longArrayOf(0, 900, -700, 400, -900, 800, -300, 600, -800, 200)
        for (i in 0 until 200) {
            val now = i * 200L
            val out = c.update(10_000 + now + noise[i % noise.size], now, playing = true)!!
            assertTrue("went back at $i: $out < $last", out >= last)
            last = out
        }
    }

    @Test fun `it keeps close to the real time`() {
        val c = SmoothClock()
        var out = 0L
        for (i in 0 until 200) {
            val now = i * 200L
            out = c.update(10_000 + now + (if (i % 2 == 0) 700 else -700), now, playing = true)!!
        }
        assertTrue("off by ${out - (10_000 + 199 * 200)}", abs(out - (10_000 + 199 * 200)) < 800)
    }

    @Test fun `a steady difference is caught up gradually`() {
        val c = SmoothClock()
        c.update(10_000, 0, playing = true)
        var out = 0L
        // the input is now 1.2 s ahead of the running clock (below the jump limit)
        for (i in 1..100) out = c.update(11_200 + i * 200L, i * 200L, playing = true)!!
        assertTrue("still off by ${11_200 + 100 * 200 - out}", abs(11_200 + 100 * 200 - out) < 300)
    }

    @Test fun `a new song (position back to the start) is followed at once`() {
        val c = SmoothClock()
        c.update(180_000, 0, playing = true)
        assertEquals(1_000L, c.update(1_000, 200, playing = true))
    }

    @Test fun `a jump forward is followed at once`() {
        val c = SmoothClock()
        c.update(10_000, 0, playing = true)
        assertEquals(40_000L, c.update(40_000, 200, playing = true))
    }

    @Test fun `on pause the clock stands`() {
        val c = SmoothClock()
        c.update(10_000, 0, playing = true)
        assertEquals(10_000L, c.update(10_000, 5_000, playing = false))
    }

    @Test fun `unknown position gives nothing`() {
        val c = SmoothClock()
        c.update(10_000, 0, playing = true)
        assertNull(c.update(null, 200, playing = true))
        assertEquals(3_000L, c.update(3_000, 400, playing = true))
    }
}
