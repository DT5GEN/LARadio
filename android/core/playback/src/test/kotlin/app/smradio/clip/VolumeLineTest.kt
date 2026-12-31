package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/** The volume of the song along a video, and the sound put together by it (D-245). */
class VolumeLineTest {
    private val rate = 44_100
    private fun tone(ms: Int, level: Float, hz: Int = 440) = Pcm(rate, ShortArray(rate * ms / 1000 * 2) { (sin(2 * PI * hz * (it / 2) / rate) * level * 32767).toInt().toShort() })
    private fun Pcm.loud(fromMs: Int, toMs: Int): Float {
        val a = rate * fromMs / 1000 * 2
        val b = rate * toMs / 1000 * 2
        return sqrt((a until b).sumOf { samples[it].toDouble() * samples[it] } / (b - a)).toFloat() / 32768
    }

    @Test fun `between the points the level goes evenly`() {
        val line = VolumeLine(listOf(VolumeLine.Point(1_000, 1f), VolumeLine.Point(2_000, 0.2f)))
        assertEquals(1f, line.at(0), 0.001f)
        assertEquals(0.6f, line.at(1_500), 0.001f)
        assertEquals(0.2f, line.at(9_000), 0.001f)
    }

    @Test fun `half sounds twice as quiet, the ends are full and silence`() {
        assertEquals(1f, VolumeLine.gain(1f), 0.001f)
        assertEquals("ten decibels", 0.316f, VolumeLine.gain(0.5f), 0.005f)
        assertEquals(0f, VolumeLine.gain(0f), 0f)
        assertEquals(1f, VolumeLine.gain(7f), 0.001f)
    }

    @Test fun `from a place on it is the same line`() {
        val line = VolumeLine(listOf(VolumeLine.Point(1_000, 1f), VolumeLine.Point(2_000, 0.2f), VolumeLine.Point(3_000, 0.8f)))
        for (from in listOf(0L, 500, 1_500, 2_000, 9_000)) for (ms in 0L..4_000 step 125) assertEquals("$from $ms", line.at(from + ms), line.from(from).at(ms), 0.001f)
    }

    @Test fun `a straight full line leaves the song as it is`() {
        val song = tone(500, 0.5f)
        assertTrue(song.samples.contentEquals(ClipMix.of(song, VolumeLine.FULL, null).samples))
    }

    @Test fun `the song goes down for the words and comes back`() {
        val line = VolumeLine(listOf(VolumeLine.Point(0, 1f), VolumeLine.Point(1_000, 1f), VolumeLine.Point(1_001, 0.5f), VolumeLine.Point(2_000, 0.5f), VolumeLine.Point(2_001, 1f)))
        val song = tone(3_000, 0.5f)
        val out = ClipMix.of(song, line, null)
        val full = song.loud(200, 900)
        assertEquals(full, out.loud(200, 900), 0.002f)
        assertEquals(full * 0.316f, out.loud(1_200, 1_900), 0.005f)
        assertEquals(full, out.loud(2_200, 2_900), 0.002f)
    }

    @Test fun `a jump of the slider does not click`() {
        // an even signal shows every step of the volume by itself
        val even = Pcm(rate, ShortArray(rate * 2) { 16_000 })
        val out = ClipMix.of(even, VolumeLine(listOf(VolumeLine.Point(499, 1f), VolumeLine.Point(500, 0f))), null)
        val steepest = (2 until out.samples.size).maxOf { abs(out.samples[it] - out.samples[it - 2]) }
        assertTrue("steepest step $steepest", steepest < 16_000 / 300)
        assertTrue("gone within 60 ms", abs(out.samples[rate * 560 / 1000 * 2].toInt()) < 400)
    }

    @Test fun `a loud song with a loud voice is held down, not cut off`() {
        val song = tone(1_000, 0.95f)
        val voice = tone(1_000, 0.95f, hz = 300)
        val out = ClipMix.of(song, VolumeLine.FULL, voice)
        assertTrue(out.peak() <= 0.985f)
        // cut off flat it would stand at the edge for many samples in a row
        var longest = 0
        var run = 0
        for (f in 1 until out.frames) { run = if (abs(out.samples[f * 2].toInt()) > 31_000 && out.samples[f * 2] == out.samples[f * 2 - 2]) run + 1 else 0; longest = maxOf(longest, run) }
        assertTrue("flat for $longest", longest < 4)
        // what is not too loud together is not touched
        val quiet = ClipMix.of(tone(500, 0.3f), VolumeLine.FULL, tone(500, 0.3f))
        assertEquals(0.6f, quiet.peak(), 0.005f)
    }

    @Test fun `a voice shorter than the song`() {
        val out = ClipMix.of(tone(1_000, 0.2f), VolumeLine.flat(0f), tone(300, 0.5f))
        assertEquals(1_000, out.ms)
        assertTrue(out.loud(50, 250) > 0.3f)
        assertEquals(0f, out.loud(500, 900), 0.0001f)
    }

    @Test fun `what is written down while the slider moves`() {
        val write = VolumeLine.Writer(0.3f)
        write.at(1_000, 0.9f)
        write.at(1_005, 0.95f)
        write.at(4_000, 0.95f)
        write.at(5_000, 0.2f)
        val line = write.line()
        assertEquals(0.3f, line.at(900), 0.001f)
        assertEquals(0.95f, line.at(1_100), 0.001f)
        assertEquals("it stands until it is moved again", 0.95f, line.at(4_900), 0.001f)
        assertEquals(0.2f, line.at(5_000), 0.001f)
    }

    @Test fun `the speakers calm down when the song is turned down`() {
        val song = tone(2_000, 0.8f, hz = 60)
        val line = VolumeLine(listOf(VolumeLine.Point(1_000, 1f), VolumeLine.Point(1_001, 0.2f)))
        val motion = SoundMotion.of(song, 60).along(line)
        assertEquals("a tone that hums on holds them half way", 0.5f, motion.bass(20), 0.05f)
        assertEquals(0.1f, motion.bass(55), 0.02f)
        assertTrue(motion.bars(55).max() < motion.bars(20).max() * 0.3f)
        assertEquals("silent", 0f, SoundMotion.of(song, 60).along(VolumeLine.flat(0f)).bass(20), 0f)
    }

    @Test fun `played in bites, and again from the beginning, it is the same`() {
        val song = tone(1_500, 0.9f)
        val out = ClipMix.of(song, VolumeLine(listOf(VolumeLine.Point(0, 1f), VolumeLine.Point(1_000, 0.4f))), tone(700, 0.8f))
        val whole = out.samples
        for (bite in listOf(441, 1_000)) {
            val got = ShortArray(whole.size)
            var at = 0
            while (at < out.frames) { val n = minOf(bite, out.frames - at); val b = ShortArray(n * 2); out.read(at, b, n); b.copyInto(got, at * 2); at += n }
            assertTrue(whole.contentEquals(got))
        }
    }
}
