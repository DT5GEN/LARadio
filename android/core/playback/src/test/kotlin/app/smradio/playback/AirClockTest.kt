package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which moment of the broadcast is heard: it stands while there is no sound and jumps when the stream is opened again. */
class AirClockTest {
    private val clock = AirClock().apply { onStation("power"); onOpened(0, sounding = false); onSound(true, 1_000) }

    private fun heard(now: Long) = clock.heard(now).atMs
    /** how far the song has gone between two moments */
    private fun heardBetween(from: Long, to: Long) = heard(to) - heard(from)

    @Test fun `with the sound on it runs with the time`() = assertEquals(10_000L, heardBetween(5_000, 15_000))

    @Test fun `on pause it stands and then goes on from the same place`() {
        val before = heard(10_000)
        clock.onSound(false, 10_000)
        assertEquals(before, heard(40_000))
        clock.onSound(true, 70_000)
        assertEquals(before, heard(70_000))
        assertEquals(before + 5_000, heard(75_000))
    }

    @Test fun `a second word about the silence does not move it`() {
        val before = heard(10_000)
        clock.onSound(false, 10_000)
        clock.onSound(false, 30_000)
        assertEquals(before, heard(50_000))
    }

    @Test fun `a jump to the live broadcast moves it by the length of the pause`() {
        val before = heard(10_000)
        clock.onSound(false, 10_000)
        clock.onSound(true, 70_000)
        clock.onSound(false, 80_000)
        clock.onOpened(80_000, sounding = false)
        // the new stream sounds after as long as the first one did
        clock.onSound(true, 81_000)
        assertEquals("71 s of the broadcast have passed", before + 71_000, heard(81_000))
    }

    @Test fun `a long pause is not cut to what the buffer holds`() {
        val before = heard(10_000)
        clock.onSound(false, 10_000)
        assertEquals(before, heard(3_600_000))
    }

    @Test fun `it knows its station`() {
        assertEquals("power", clock.heard(5_000).station)
        clock.onStation("kroq")
        assertEquals("kroq", clock.heard(5_000).station)
    }
}
