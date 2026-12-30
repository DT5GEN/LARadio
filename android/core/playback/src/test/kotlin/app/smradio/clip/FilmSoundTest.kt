package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ShortBuffer.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Filming along with a song: what was heard at which moment, the voice in its place, the song under the words (D-244, D-245). */
class FilmSoundTest {
    private val rate = 44_100
    private val second = 1_000_000_000L

    @Test fun `a frame of the camera and the song that was heard then`() {
        val clock = FilmClock(rate, leadMs = 1_000)
        assertNull("nothing has been heard yet", clock.songUs(5 * second))
        // at the moment of 10 s the sample 1.5 s after the beginning came out: half a second of the song
        clock.heard(rate * 3L / 2, 10 * second)
        assertEquals(500_000L, clock.songUs(10 * second)!!)
        assertEquals(540_000L, clock.songUs(10 * second + 40_000_000))
        assertEquals("before the song", -100_000L, clock.songUs(10 * second - 600_000_000))
    }

    @Test fun `ten minutes later the first moment is still in its place`() {
        val clock = FilmClock(rate, leadMs = 1_000)
        // the crystal of the headphones is a little fast: 100 samples of a million
        val real = rate * 1.0001
        fun at(s: Double) = clock.heard((s * real).toLong(), (s * second).toLong())
        for (s in 2..600) at(s.toDouble())
        val begins = clock.songUs(2 * second)!!
        assertTrue("$begins", abs(begins - 1_000_200) < 1_000)
        assertTrue(abs(clock.songUs(600 * second)!! - 599_060_000) < 1_000)
    }

    @Test fun `a microphone with a pace of its own is right at the beginning and at the end`() {
        val minutes = 60 * 3
        val said = ShortArray(rate * minutes).also { it[rate] = 20_000; it[it.size - rate] = 20_000 }
        // by the clock of the song it took 40 ms more
        val v = VoiceTake.placed(wrap(said), rate, 0, minutes * 1_000_000L + 40_000, rate * (minutes + 1))
        fun top(from: Int, to: Int): Int { val a = ShortArray((to - from) * 2); v.read(from, a, to - from); return from + (0 until to - from).maxBy { abs(a[it * 2].toInt()) } }
        near(rate, top(0, rate * 2), 12)
        near(rate * (minutes - 1) + rate * 40 / 1000, top(rate * (minutes - 2), rate * minutes), 12)
    }

    @Test fun `the camera may count the sleep of the phone too`() {
        val now = 100 * second
        val sleep = 5_000 * second
        assertEquals(now - 30_000_000, FilmClock.toMono(now - 30_000_000, now, now + sleep))
        assertEquals(now - 30_000_000, FilmClock.toMono(now + sleep - 30_000_000, now, now + sleep))
        assertEquals("a phone that has not slept", now - 1, FilmClock.toMono(now - 1, now, now))
    }

    @Test fun `the voice stands where it was said`() {
        val said = ShortArray(rate) { if (it == rate / 2) 10_000 else 0 }
        fun peakAt(p: Pcm) = (0 until p.frames).maxBy { abs(p.samples[it * 2].toInt()) }
        // the microphone was on 0.2 s before the song
        near(rate * 3 / 10, peakAt(VoiceTake.placed(wrap(said), rate, -200_000, 800_000, rate * 2)), 2)
        near(rate * 6 / 10, peakAt(VoiceTake.placed(wrap(said), rate, 100_000, 1_100_000, rate * 2)), 2)
        assertEquals(rate * 2, VoiceTake.placed(wrap(said), rate, 0, 1_000_000, rate * 2).frames)
    }
    private fun near(a: Int, b: Int, within: Int) = assertTrue("$a and $b", abs(a - b) <= within)

    @Test fun `a shut microphone gives zeros, a quiet room does not`() {
        assertTrue(VoiceTake.silent(wrap(ShortArray(rate))))
        assertTrue(VoiceTake.silent(wrap(ShortArray(0))))
        assertFalse(VoiceTake.silent(wrap(ShortArray(rate) { (Random(it).nextInt(-12, 12)).toShort() })))
        assertFalse("shut only at first", VoiceTake.silent(wrap(ShortArray(rate).also { a -> for (i in rate / 2 until rate) a[i] = (i % 30).toShort() })))
    }

    @Test fun `a quiet voice is brought up, noise is not blown up without end`() {
        val quiet = ShortArray(rate) { (sin(2 * PI * 200 * it / rate) * 4_000).toInt().toShort() }
        val up = VoiceTake.placed(wrap(quiet), rate, 0, 1_000_000, rate).peak()
        assertTrue("$up", up in 0.4f..0.55f)
        val noise = ShortArray(rate) { (Random(it).nextInt(-60, 60)).toShort() }
        assertTrue(VoiceTake.placed(wrap(noise), rate, 0, 1_000_000, rate).peak() < 0.01f)
    }

    @Test fun `the line is drawn anew only where the slider was touched`() {
        val old = VolumeLine(listOf(VolumeLine.Point(0, 1f), VolumeLine.Point(10_000, 0f)))
        val write = VolumeLine.Writer(0.2f, 4_000)
        write.at(5_000, 0.9f)
        val line = old.redone(write.line(), 4_000, 6_000)
        assertEquals(old.at(2_000), line.at(2_000), 0.01f)
        assertEquals(0.2f, line.at(4_500), 0.01f)
        assertEquals(0.9f, line.at(5_900), 0.01f)
        assertEquals(old.at(8_000), line.at(8_000), 0.01f)
    }

    @Test fun `the song goes down for the words and comes back after them`() {
        val r = Random(1)
        val sound = ShortArray(rate * 6 * 2)
        for (f in 0 until rate * 6) {
            val t = f.toFloat() / rate
            val words = t in 2f..3f || t in 3.3f..4f
            val s = (r.nextInt(-150, 150) + if (words) sin(2 * PI * 180 * t) * 9_000 else 0.0).toInt().toShort()
            sound[f * 2] = s; sound[f * 2 + 1] = s
        }
        val voice = Pcm(rate, sound)
        val line = Quieter.under(voice, VolumeLine.FULL)
        assertEquals(1f, line.at(1_000), 0.01f)
        assertTrue("already down at the first word", line.at(2_050) < 0.5f)
        assertTrue("a breath between the words is no end", line.at(3_150) < 0.5f)
        assertEquals(1f, line.at(5_500), 0.01f)
        val low = VolumeLine.flat(0.5f)
        assertTrue("what the listener has drawn stays under it", Quieter.under(voice, low).at(2_500) < 0.25f)
        assertEquals(0.5f, Quieter.under(voice, low).at(1_000), 0.01f)
    }

    @Test fun `no words, nothing goes down`() {
        val noise = Pcm(rate, ShortArray(rate * 4) { Random(it / 2).nextInt(-150, 150).toShort() })
        assertEquals(VolumeLine.FULL, Quieter.under(noise, VolumeLine.FULL))
    }
}
