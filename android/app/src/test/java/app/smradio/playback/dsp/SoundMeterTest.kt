package app.smradio.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.exoplayer.audio.AudioSink
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bars show what is heard, not what has been decoded: between the two there may be most of a second. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SoundMeterTest {
    private val meter = SoundMeter()
    private val eq = EqAudioProcessor(EqController(), meter)
    private var heardUs = AudioSink.CURRENT_POSITION_NOT_SET
    /** a sink that passes the sound through the processors and keeps it, as the real one does */
    private val sink = meter.sink(Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AudioSink::class.java)) { _, m, args ->
        when (m.name) {
            "handleBuffer" -> { eq.queueInput(args[0] as ByteBuffer); meter.tap.queueInput(eq.output); meter.tap.output; true }
            "getCurrentPositionUs" -> heardUs
            else -> null
        }
    } as AudioSink)

    @Before fun look() { SpectrumBus.appForeground = true; SpectrumBus.show() }
    @After fun away() { SpectrumBus.hide(); SpectrumBus.appForeground = false }

    private fun format(rate: Int) { val f = AudioFormat(rate, 2, C.ENCODING_PCM_16BIT); for (p in listOf(eq, meter.tap)) { p.configure(f); p.flush() } }

    /** [ms] of sound from [fromMs] on: silence with a kick at the middle of every second */
    private fun give(fromMs: Int, ms: Int, rate: Int, startUs: Long) {
        val n = rate * ms / 1000
        val b = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until n) {
            val t = (fromMs / 1000.0 + i.toDouble() / rate + 0.5) % 1.0
            val v = (20_000 * sin(2 * PI * 60 * t) * exp(-t / 0.05)).toInt().toShort()
            b.putShort(v); b.putShort(v)
        }
        b.flip()
        sink.handleBuffer(b, startUs + fromMs * 1000L, 1)
    }

    /** when the bass stood high, ms of the sound */
    private fun beats(portion: Int, rate: Int, startUs: Long, seconds: Int = 4): List<Int> {
        sink.flush(); format(rate); sink.pause()
        val seen = ArrayList<Int>()
        var given = 0
        var after = 0L
        for (now in 0 until seconds * 1000 step 40) {
            while (given - now < 750) { give(given, portion, rate, startUs); given += portion }
            heardUs = startUs + now * 1000L
            sink.getCurrentPositionUs(false)
            val bands = FloatArray(MeterScale.BANDS) { MeterScale.NOTHING }
            after = meter.heard(after, 0, bands)!!
            if (bands.max() > 15f) seen += now
        }
        return seen
    }

    @Test fun `a beat is shown when it is heard, in any portions and at any rate`() {
        for (portion in listOf(20, 100, 700)) for (rate in listOf(22_050, 44_100, 48_000)) for (start in listOf(0L, 1_000_000_000_000L)) {
            val first = beats(portion, rate, start).groupBy { it / 1000 }.values.map { it.first() % 1000 }
            assertEquals("$portion ms, $rate Hz", 4, first.size)
            for (at in first) assertTrue("$portion ms, $rate Hz: $at", at in 480..560)
        }
    }

    @Test fun `another place of the sound shows nothing of the old one`() {
        beats(20, 44_100, 0)
        sink.flush()
        assertNull(meter.heard(0, 0, FloatArray(MeterScale.BANDS)))
        assertEquals(4, beats(20, 44_100, 30_000_000).groupBy { it / 1000 }.size)
    }

    @Test fun `nobody looks, nothing is measured, and it finds its place again`() {
        sink.flush(); format(44_100); sink.pause()
        give(0, 1_000, 44_100, 0)
        SpectrumBus.appForeground = false
        give(1_000, 1_000, 44_100, 0)
        SpectrumBus.appForeground = true
        give(2_000, 1_000, 44_100, 0)
        fun at(ms: Int): Float {
            heardUs = ms * 1000L
            sink.getCurrentPositionUs(false)
            return FloatArray(MeterScale.BANDS) { MeterScale.NOTHING }.also { meter.heard((ms - 100) * 1000L, 0, it) }.max()
        }
        assertTrue(at(600) > 15f)
        assertEquals(MeterScale.NOTHING, at(1_600), 0f)
        assertTrue(at(2_600) > 15f)
    }

    @Test fun `the sound passes as it was`() {
        format(44_100)
        val b = ByteBuffer.allocateDirect(400).order(ByteOrder.nativeOrder())
        for (i in 0 until 200) b.putShort((i * 100).toShort())
        b.flip()
        meter.tap.queueInput(b)
        val out = meter.tap.output
        for (i in 0 until 200) assertEquals((i * 100).toShort(), out.getShort())
    }
}
