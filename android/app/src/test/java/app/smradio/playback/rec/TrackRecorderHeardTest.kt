package app.smradio.playback.rec

import androidx.test.core.app.ApplicationProvider
import app.smradio.debug.DebugLog
import java.io.ByteArrayOutputStream
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-162 from the player's side: the recorder learns which song is heard from the title the player reports
 * ([TrackRecorder.onHeard]) and takes it when the player is far behind the air after a long pause, even when the
 * bitrate points at a later song. The stream comes in through the tap, the way [IcyTeeDataSource] feeds it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TrackRecorderHeardTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val recorder = TrackRecorder(context, RecordingStore(context), OkHttpClient())

    /** three songs of 60 s of 128 kbps MP3 as a station sends them: a title every [METAINT] bytes of sound */
    private fun play(vararg titles: String) {
        val out = ByteArrayOutputStream()
        var sinceMeta = 0
        var said: String? = null
        for (title in titles) for (frame in 0 until FRAMES_PER_MINUTE) {
            for (b in FRAME) {
                if (sinceMeta == METAINT) {
                    val text = if (title != said) "StreamTitle='$title';" else ""
                    said = title
                    val blocks = (text.length + 15) / 16
                    out.write(blocks)
                    out.write(text.toByteArray().copyOf(blocks * 16))
                    sinceMeta = 0
                }
                out.write(b.toInt())
                sinceMeta++
            }
        }
        val headers = mapOf("Content-Type" to listOf("audio/mpeg"), "icy-metaint" to listOf("$METAINT"), "icy-br" to listOf("128"))
        val connection = recorder.tap.onOpen(headers, "http://radio.test/stream")
        val bytes = out.toByteArray()
        var at = 0
        while (at < bytes.size) {
            val n = minOf(8_192, bytes.size - at)
            connection.onBytes(bytes, at, n)
            at += n
        }
    }

    private fun songNow(): String = recorder.songClock().also { assertNotNull("a song at the listening place", it) }!!.title

    @Test fun `after a pause the song the player names wins over the bitrate`() {
        play("Artist - Song A", "Artist - Song B", "Artist - Song C")
        // the player still holds 100 s: by the bitrate the listener is in song B, 20 s into it
        recorder.aheadMs = 100_000
        assertEquals("by the bitrate", "Artist - Song B", songNow())
        recorder.onHeard("Artist - Song A")
        assertEquals("by the title the player reached", "Artist - Song A", songNow())
    }

    @Test fun `a title the buffer does not hold leaves the bitrate in charge`() {
        play("Artist - Song A", "Artist - Song B", "Artist - Song C")
        recorder.aheadMs = 100_000
        recorder.onHeard("Someone - Else")
        assertEquals("Artist - Song B", songNow())
    }

    @Test fun `an emptied player hears the air at once`() {
        play("Artist - Song A", "Artist - Song B", "Artist - Song C")
        recorder.aheadMs = 100_000
        recorder.onHeard("Artist - Song A")
        recorder.onPlayerEmptied()
        assertEquals(0L, recorder.aheadMs)
        assertEquals("Artist - Song C", songNow())
    }

    @Test fun `REC writes down which song it takes and why`() {
        play("Artist - Song A", "Artist - Song B", "Artist - Song C")
        recorder.aheadMs = 100_000
        recorder.onHeard("Artist - Song A")
        recorder.toggle(RecMeta("s", "Station", emptyList()))
        val line = waitFor { l -> l.startsWith("слушатель на") }
        assertTrue(line, line.contains("в песне «Artist - Song A»") && line.contains("по названию в плеере") && line.contains("кбит/с по кадрам"))
    }

    private fun waitFor(match: (String) -> Boolean): String {
        repeat(200) {
            DebugLog.recent(500).map { it.msg }.lastOrNull(match)?.let { return it }
            Thread.sleep(20)
        }
        throw AssertionError("no such line in the log")
    }

    private companion object {
        const val METAINT = 16_000
        /** MPEG-1 Layer III, 128 kbps, 44.1 kHz, no padding: 417 bytes, 26.1 ms */
        val FRAME = ByteArray(417).also { it[0] = 0xFF.toByte(); it[1] = 0xFB.toByte(); it[2] = 0x90.toByte(); it[3] = 0x64 }
        const val FRAMES_PER_MINUTE = 2_297
    }
}
