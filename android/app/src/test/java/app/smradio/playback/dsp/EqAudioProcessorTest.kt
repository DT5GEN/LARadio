package app.smradio.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import app.smradio.debug.DebugLog
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** The equalizer as the player runs it: 16-bit sound in buffers, switched and moved while it plays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EqAudioProcessorTest {
    private val eq = EqController()
    private val p = EqAudioProcessor(eq)
    private var phase = 0

    private fun open(rate: Int, channels: Int = 2) {
        p.configure(AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        p.flush()
    }

    /** [ms] of a tone, in buffers as the player gives them: what comes out, one channel. */
    private fun play(hz: Double, rate: Int, channels: Int = 2, ms: Int = 1_000): List<Short> {
        val out = ArrayList<Short>()
        var left = rate * ms / 1000
        while (left > 0) {
            val n = minOf(left, 1_152)
            val b = ByteBuffer.allocateDirect(n * channels * 2).order(ByteOrder.nativeOrder())
            repeat(n) { val v = tone(hz, rate); repeat(channels) { b.putShort(v) } }
            b.flip()
            p.queueInput(b)
            val y = p.output
            while (y.hasRemaining()) { out += y.getShort(); repeat(channels - 1) { y.getShort() } }
            left -= n
        }
        return out
    }

    private fun tone(hz: Double, rate: Int) = (3_000 * sin(2 * PI * hz * phase++ / rate)).toInt().toShort()

    /** Loudness against the tone that went in, over the second half. */
    private fun db(x: List<Short>): Double {
        val end = x.drop(x.size / 2)
        return 20 * log10(sqrt(end.sumOf { it.toDouble() * it } / end.size) / (3_000 / sqrt(2.0)))
    }

    private fun lines() = DebugLog.recent(4_000).filter { it.tag == "Eq" }.map { it.msg }

    @Test fun `the faders work on both main stations - 22 050 and 24 000 Hz, one channel`() {
        for (rate in listOf(22_050, 24_000, 44_100, 48_000)) for (channels in 1..2) {
            open(rate, channels)
            eq.update(true, EqPreset.TREBLE.gains)
            val treble = db(play(8_000.0, rate, channels)) - db(play(300.0, rate, channels))
            eq.update(true, EqPreset.MORE_BASS.gains)
            val bass = db(play(120.0, rate, channels)) - db(play(2_000.0, rate, channels))
            assertTrue("$rate Hz, $channels ch: treble $treble, bass $bass", treble > 7 && bass > 7)
        }
    }

    @Test fun `switched off or at zero it passes the sound untouched`() {
        open(44_100)
        for ((on, gains) in listOf(false to EqPreset.TREBLE.gains, true to EqPreset.FLAT.gains)) {
            eq.update(on, gains)
            phase = 0
            val x = List(44_100) { tone(1_000.0, 44_100) }
            phase = 0
            assertArrayEquals(x.toShortArray(), play(1_000.0, 44_100).toShortArray())
        }
    }

    @Test fun `while "compare" is held the sound is without the equalizer, without a click`() {
        open(44_100)
        eq.update(true, EqPreset.MORE_BASS.gains)
        val with = db(play(120.0, 44_100))
        eq.compare(true)
        val turn = play(120.0, 44_100, ms = 50)
        val without = db(play(120.0, 44_100))
        eq.compare(false)
        val back = play(120.0, 44_100, ms = 50)
        assertEquals(0.0, without, 0.05)
        assertTrue("$with", with > 3)
        assertEquals(with, db(play(120.0, 44_100)), 0.1)
        // a tone of 120 Hz moves by a few hundred steps at most from one sample to the next
        for (part in listOf(turn, back)) assertTrue(part.zipWithNext { a, b -> abs(a - b) }.max() < 400)
    }

    @Test fun `the log says once how it works - at the start of the sound and when the fader is let go`() {
        DebugLog.clear()
        eq.update(true, EqPreset.TREBLE.gains)
        open(22_050, 1)
        play(1_000.0, 22_050, 1, ms = 200)
        assertEquals(1, lines().size)
        for (part in listOf("вкл", "22050 Гц", "1 кан", "16 бит", "работает")) assertTrue(lines()[0], part in lines()[0])
        // the finger moves the fader: many values, one line
        for (i in 1..10) { eq.update(true, listOf(i.toFloat(), 0f, 0f, 0f, 0f)); play(1_000.0, 22_050, 1, ms = 100) }
        play(1_000.0, 22_050, 1, ms = 2_000)
        assertEquals(2, lines().size)
        assertTrue(lines()[1], "+10" in lines()[1])
        eq.update(false, EqPreset.TREBLE.gains)
        play(1_000.0, 22_050, 1, ms = 2_000)
        assertTrue(lines().last(), "выкл" in lines().last())
    }

    @Test fun `the next station with the same sound has its own line`() {
        DebugLog.clear()
        open(44_100)
        play(1_000.0, 44_100, ms = 200)
        open(44_100)
        play(1_000.0, 44_100, ms = 200)
        assertEquals(2, lines().size)
    }

    @Test fun `a sound it cannot work with is named in the log`() {
        DebugLog.clear()
        assertEquals(AudioFormat.NOT_SET, p.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_FLOAT)))
        assertFalse(p.isActive)
        assertTrue(lines().single(), "не работает" in lines().single())
    }
}
