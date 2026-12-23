package app.smradio.playback.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

/**
 * The equalizer filter measured like a meter would: a steady sine goes through, and its level after the filter
 * is compared with the level before, in decibels.
 */
class BiquadTest {
    private val rate = 48_000

    /** Gain in dB of [filter] for a sine of [hz], measured once the filter has settled. */
    private fun gainDb(filter: Biquad, hz: Double, channel: Int = 0): Double {
        val n = rate // one second
        var peak = 0.0
        for (i in 0 until n) {
            val y = filter.process(sin(2 * PI * hz * i / rate), channel)
            if (i > n / 2) peak = maxOf(peak, abs(y))
        }
        return 20 * log10(peak)
    }

    private fun band(spec: BandSpec, db: Double) = Biquad(1).apply { configure(spec, db, rate) }

    @Test fun `a peaking band lifts its own frequency by the gain set`() {
        val spec = BandSpec(910.0, BandType.PEAKING, 1.0)
        assertEquals(6.0, gainDb(band(spec, 6.0), 910.0), 0.1)
        assertEquals(-9.0, gainDb(band(spec, -9.0), 910.0), 0.1)
    }

    @Test fun `a peaking band leaves far frequencies almost as they are`() =
        assertEquals(0.0, gainDb(band(BandSpec(910.0, BandType.PEAKING, 1.0), 6.0), 12_000.0), 0.3)

    @Test fun `the low shelf lifts the bass and not the treble`() {
        val spec = BandSpec(60.0, BandType.LOW_SHELF, 0.707)
        assertEquals(6.0, gainDb(band(spec, 6.0), 10.0), 0.3)
        assertEquals(0.0, gainDb(band(spec, 6.0), 5_000.0), 0.1)
    }

    @Test fun `the high shelf lifts the treble and not the bass`() {
        val spec = BandSpec(14_000.0, BandType.HIGH_SHELF, 0.707)
        assertEquals(-6.0, gainDb(band(spec, -6.0), 22_000.0), 0.5)
        assertEquals(0.0, gainDb(band(spec, -6.0), 200.0), 0.1)
    }

    @Test fun `no gain passes the sound through untouched`() {
        val f = band(EQ_BANDS[2], 0.0)
        for (x in listOf(0.5, -0.25, 1.0)) assertEquals(x, f.process(x, 0), 0.0)
    }

    @Test fun `on a low sample rate the top band moves down, it is not switched off`() {
        // POWER 106 sends 22 050 Hz and REAL 92.3 24 000 Hz (log 23.12): the old top band at 14 kHz did nothing there
        for (low in listOf(8_000, 11_025, 16_000, 22_050, 24_000)) {
            val f = Biquad(1).apply { configure(EQ_BANDS.last(), 12.0, low) }
            assertTrue("$low Hz", f.gainDbAt(low * 0.45, low) > 9.0)
        }
        assertEquals(6_500.0, EQ_BANDS.last().hzAt(22_050), 0.0)
        assertTrue(EQ_BANDS.last().hzAt(11_025) < 11_025 * 0.4)
    }

    @Test fun `the counted gain is the measured one`() {
        for (spec in EQ_BANDS) for (hz in listOf(100.0, 1_000.0, 7_000.0)) {
            assertEquals(gainDb(band(spec, 9.0), hz), band(spec, 9.0).gainDbAt(hz, rate), 0.1)
        }
    }

    @Test fun `switching a band back to zero makes it flat again`() {
        val f = band(EQ_BANDS[1], 9.0)
        f.configure(EQ_BANDS[1], 0.0, rate)
        f.reset()
        assertEquals(0.7, f.process(0.7, 0), 0.0)
    }

    @Test fun `each channel keeps its own state`() {
        val f = Biquad(2).apply { configure(EQ_BANDS[1], 9.0, rate) }
        f.process(1.0, 0)
        assertEquals(0.0, f.process(0.0, 1), 0.0)
    }

    @Test fun `reset forgets the ringing of the last sound`() {
        val f = band(EQ_BANDS[1], 9.0)
        f.process(1.0, 0)
        assertTrue(f.process(0.0, 0) != 0.0)
        f.reset()
        assertEquals(0.0, f.process(0.0, 0), 0.0)
    }

    // where a phone speaker sounds and a 128K stream still has something; 60 Hz and 14 kHz were neither (D-199)
    @Test fun `five bands from bass to treble, shelves at the ends`() {
        assertEquals(listOf(160.0, 400.0, 1_100.0, 3_000.0, 6_500.0), EQ_BANDS.map { it.hz })
        assertEquals(listOf(BandType.LOW_SHELF, BandType.PEAKING, BandType.PEAKING, BandType.PEAKING, BandType.HIGH_SHELF), EQ_BANDS.map { it.type })
    }
}
