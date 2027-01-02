package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Test

/** D-286: the bitrate on the display: what the frames say, then the station, then the catalogue. */
class StreamRateTest {
    private val rate = StreamRate()
    private var ms = 0L
    private var bytes = 0L

    /** [sec] of sound of [kbps] have come by [now] */
    private fun sound(now: Long, kbps: Double, sec: Int = 1, header: Int = 0, catalog: Int = 0): Int {
        ms += sec * 1_000L; bytes += (kbps * 125 * sec).toLong()
        return rate.update(now, bytes, ms, header, catalog)
    }

    @Test fun `the frames, then the header, then the catalogue, else nothing`() {
        assertEquals(0, StreamRate().update(0, 0, 0, 0, 0))
        assertEquals(64, StreamRate().update(0, 0, 0, 0, 64))
        assertEquals(96, StreamRate().update(0, 0, 0, 96, 64))
        assertEquals(128, StreamRate().update(0, 160_000, 10_000, 96, 64))
        assertEquals("two seconds are too little for a stream of a changing bitrate", 96, StreamRate().update(0, 32_000, 2_000, 96, 64))
    }

    @Test fun `a number no stream has is not believed`() {
        assertEquals(64, StreamRate().update(0, 0, 0, 1, 64))
        assertEquals("bits, not kilobits", 128, StreamRate().update(0, 0, 0, 128_000, 64))
        assertEquals(0, StreamRate().update(0, 0, 0, -1, 5_000_000))
    }

    @Test fun `what is near a usual value is that value`() {
        for ((counted, shown) in listOf(127.1 to 128, 129.9 to 128, 117.0 to 128, 114.0 to 114, 131.0 to 128, 33.9 to 32, 47.2 to 48, 70.0 to 64, 72.4 to 72, 105.0 to 96, 251.0 to 256, 319.6 to 320, 224.2 to 224, 400.3 to 400))
            assertEquals("$counted", shown, StreamRate.rounded(counted))
    }

    @Test fun `another number has to hold for ten seconds`() {
        assertEquals(64, rate.update(0, 0, 0, 0, 64))
        for (s in 4..13) assertEquals("second $s", 64, sound(s * 1_000L, 128.0, if (s == 4) 4 else 1, catalog = 64))
        assertEquals(128, sound(14_000, 128.0, catalog = 64))
    }

    @Test fun `what has gone back in ten seconds was never shown`() {
        assertEquals(128, rate.update(0, 0, 0, 128, 0))
        assertEquals(128, rate.update(1_000, 0, 0, 64, 0))
        assertEquals(128, rate.update(8_000, 0, 0, 128, 0))
        assertEquals("the ten seconds begin again", 128, rate.update(12_000, 0, 0, 64, 0))
        assertEquals(64, rate.update(22_000, 0, 0, 64, 0))
    }

    @Test fun `a changing bitrate gives one number that stands`() {
        val shown = LinkedHashSet<Int>()
        val loud = listOf(140.0, 190.0, 120.0, 230.0, 150.0, 205.0)
        for (s in 0 until 600) sound(s * 1_000L, loud[s % loud.size]).let { if (it > 0) shown += it }
        assertEquals(1, shown.size)
    }

    @Test fun `another stream begins anew, a reset clock does not blink`() {
        sound(0, 128.0, 10)
        ms = 0; bytes = 0
        assertEquals("the same stream is connected again", 128, rate.update(1_000, 0, 0, 0, 0))
        rate.reset()
        assertEquals(0, rate.update(2_000, 0, 0, 0, 0))
        assertEquals(64, sound(3_000, 64.0, 10))
    }

    @Test fun `another variant of the same station is counted from its own beginning`() {
        sound(0, 64.0, 600)
        rate.recount(bytes, ms)
        for (s in 1..4) assertEquals(64, sound(s * 1_000L, 256.0))
        for (s in 5..13) assertEquals("second $s", 64, sound(s * 1_000L, 256.0))
        assertEquals(256, sound(14_000, 256.0))
    }
}
