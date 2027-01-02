package app.smradio.playback.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A level is shown when its sound is heard, in whatever portions the sound came. */
class LevelTrailTest {
    private fun LevelTrail.seen(after: Long, upto: Long): Float {
        val into = FloatArray(MeterScale.BANDS) { MeterScale.NOTHING }
        loudest(after, upto, into)
        return into[3]
    }

    private fun LevelTrail.put(ms: Int, db: Float) { begin(ms * 1_000L); set(0, 3, db); publish() }

    @Test fun `the loudest since the last look, nothing of what is not heard yet`() {
        val trail = LevelTrail()
        for (ms in 0 until 1_000 step 10) trail.put(ms, if (ms == 340) 20f else 2f)
        assertEquals(2f, trail.seen(200_000, 330_000), 0f)
        assertEquals(20f, trail.seen(330_000, 400_000), 0f)
        assertEquals(2f, trail.seen(340_000, 400_000), 0f)
        assertEquals(MeterScale.NOTHING, trail.seen(1_200_000, 1_300_000), 0f)
    }

    @Test fun `the beat is in its time whatever the portions are`() {
        for (portion in listOf(20, 70, 250, 700)) {
            val trail = LevelTrail()
            var written = 0
            val shown = ArrayList<Int>()
            // the sound is written a portion at a time, as soon as less than 750 ms wait
            for (now in 0 until 5_000 step 40) {
                while (written - now < 750) { repeat(portion / 10) { trail.put(written, if (written % 1_000 == 500) 20f else 2f); written += 10 } }
                if (trail.seen((now - 40) * 1_000L, now * 1_000L) > 10f) shown += now
            }
            assertEquals("portions of $portion", 5, shown.size)
            for ((i, at) in shown.withIndex()) assertTrue("$at", at - (i * 1_000 + 500) in 0..40)
        }
    }

    @Test fun `another place of the sound starts anew`() {
        val trail = LevelTrail()
        trail.put(500, 20f)
        trail.clear()
        assertEquals(MeterScale.NOTHING, trail.seen(0, 900_000), 0f)
        trail.put(100, 7f)
        assertEquals(7f, trail.seen(0, 900_000), 0f)
    }

    @Test fun `it goes round and keeps the last seconds`() {
        val trail = LevelTrail()
        for (ms in 0 until 60_000 step 10) trail.put(ms, ms / 10_000f)
        assertEquals(5.7f, trail.seen(57_000_000 - 20_000, 57_000_000), 0.01f)
    }

    @Test fun `the volume moves the bars gently`() {
        assertEquals(0f, MeterScale.volumeDb(15, 15), 0f)
        assertEquals(-MeterScale.SEGMENT_DB, MeterScale.volumeDb(5, 10), 0.01f)
        assertEquals(-2 * MeterScale.SEGMENT_DB, MeterScale.volumeDb(0, 15), 0f)
        assertEquals("no volume to speak of", 0f, MeterScale.volumeDb(0, 0), 0f)
    }

    @Test fun `segments are even, the top one stands at the same place in a short bar`() {
        assertEquals(0, MeterScale.lit(0f, 8))
        assertEquals(1, MeterScale.lit(0.1f, 8))
        assertEquals(2, MeterScale.lit(3.6f, 8))
        assertEquals(7, MeterScale.lit(24.4f, 8))
        for (segments in listOf(6, 8, 12)) { assertEquals(segments - 1, MeterScale.lit(24.4f, segments)); assertEquals(segments, MeterScale.lit(24.6f, segments)) }
        assertEquals(8, MeterScale.lit(90f, 8))
    }

    @Test fun `the clock of the sound goes on between two looks and stands in a pause`() {
        val clock = SoundClock()
        assertEquals(null, clock.nowUs(0))
        clock.playing(true, 0)
        clock.at(1_000_000, 5_000_000)
        assertEquals(1_004_000L, clock.nowUs(9_000_000))
        // the sound is stuck: the clock does not run away
        assertEquals(1_000_000L + SoundClock.MOST_US, clock.nowUs(5_000_000_000))
        clock.at(1_010_000, 15_000_000)
        clock.playing(false, 17_000_000)
        assertEquals(1_012_000L, clock.nowUs(90_000_000))
        clock.playing(true, 100_000_000)
        assertEquals(1_013_000L, clock.nowUs(101_000_000))
        clock.clear()
        assertEquals(null, clock.nowUs(101_000_000))
    }
}
