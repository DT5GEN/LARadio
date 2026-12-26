package app.smradio.playback.rec

import android.os.VibrationAttributes
import android.os.Vibrator
import androidx.test.core.app.ApplicationProvider
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** The start of a recording is felt, the same in the three modes of REC; waiting for a song is not a start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RecStartBuzzTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val recorder = TrackRecorder(context, RecordingStore(context), OkHttpClient())
    private val vibrator = shadowOf(context.getSystemService(Vibrator::class.java))
    private val radio by lazy {
        recorder.tap.onOpen(mapOf("Content-Type" to listOf("audio/mpeg"), "icy-metaint" to listOf("$METAINT"), "icy-br" to listOf("128")), "http://radio.test/stream")
    }

    /** a title, then half a minute of sound */
    private fun send(title: String) {
        val out = ByteArrayOutputStream()
        repeat(CHUNKS) { i ->
            val text = if (i == 0) "StreamTitle='$title';" else ""
            val blocks = (text.length + 15) / 16
            // the first block of a connection comes after METAINT bytes of sound
            out.write(SOUND)
            out.write(blocks)
            out.write(text.toByteArray().copyOf(blocks * 16))
        }
        radio.onBytes(out.toByteArray(), 0, out.size())
    }

    private fun press(continuous: Boolean = false, wholeOnly: Boolean = false) = recorder.toggle(RecMeta("s", "Station", emptyList(), continuous, wholeOnly))

    private fun wait(what: String, until: () -> Boolean) {
        repeat(200) { if (until()) return; Thread.sleep(20) }
        throw AssertionError("not $what: ${recorder.state.value}")
    }

    private fun assertStartIsFelt() {
        wait("recording") { recorder.state.value.recording }
        wait("felt") { vibrator.isVibrating }
        assertEquals(60L, vibrator.milliseconds)
        assertEquals("the switch of the phone rules it", VibrationAttributes.USAGE_TOUCH, (vibrator.vibrationAttributesFromLastVibration as VibrationAttributes).usage)
    }

    @Test fun `one song`() {
        send("Artist - Song A")
        press()
        assertStartIsFelt()
    }

    @Test fun `the air`() {
        send("Artist - Song A")
        press(continuous = true)
        assertStartIsFelt()
    }

    @Test fun `whole songs - not while it waits, but when the song begins`() {
        send("Artist - Song A")
        press(wholeOnly = true)
        wait("waiting") { recorder.state.value.armed }
        assertFalse(vibrator.isVibrating)
        send("Artist - Song B")
        assertStartIsFelt()
        assertTrue(recorder.state.value.title == "Artist - Song B")
    }

    private companion object {
        const val METAINT = 16_000
        const val CHUNKS = 30
        /** frames of 417 bytes, MPEG-1 layer III, 128 kbps, 44.1 kHz */
        val SOUND = ByteArray(METAINT) { i -> when (i % 417) { 0 -> 0xFF; 1 -> 0xFB; 2 -> 0x90; else -> 0 }.toByte() }
    }
}
