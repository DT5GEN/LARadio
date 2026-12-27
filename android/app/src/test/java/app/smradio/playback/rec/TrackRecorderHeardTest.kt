package app.smradio.playback.rec

import androidx.test.core.app.ApplicationProvider
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import java.io.ByteArrayOutputStream
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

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
    private fun stream(vararg titles: String): ByteArray {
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
        return out.toByteArray()
    }

    private fun open(): TrackRecorder.Tap.Connection {
        val headers = mapOf("Content-Type" to listOf("audio/mpeg"), "icy-metaint" to listOf("$METAINT"), "icy-br" to listOf("128"))
        return recorder.tap.onOpen(headers, "http://radio.test/stream")
    }

    private fun TrackRecorder.Tap.Connection.send(bytes: ByteArray, from: Int = 0, to: Int = bytes.size) {
        var at = from
        while (at < to) {
            val n = minOf(8_192, to - at)
            onBytes(bytes, at, n)
            at += n
        }
    }

    private fun play(vararg titles: String) = open().send(stream(*titles))

    @Test fun `what the old connection still brings after a new one is open does not disturb it`() {
        val old = open()
        val bytes = stream("Artist - Song A", "Artist - Song B")
        old.send(bytes, 0, 50_000)
        val fresh = open()
        fresh.send(bytes, 0, 50_000)
        old.send(bytes, 50_000, 55_000)
        old.onClose()
        fresh.send(bytes, 50_000)
        assertEquals("Artist - Song B", songNow())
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
        // the log is one for all the tests of the process
        DebugLog.clear()
        recorder.toggle(RecMeta("s", "Station", emptyList()))
        val line = waitFor { l -> l.startsWith("слушатель на") }
        assertTrue(line, line.contains("в песне «Artist - Song A»") && line.contains("по названию в плеере") && line.contains("кбит/с по кадрам"))
    }

    private fun waitForState(what: String, match: (RecState) -> Boolean): RecState {
        repeat(200) {
            recorder.state.value.let { if (match(it)) return it }
            Thread.sleep(20)
        }
        throw AssertionError("$what: ${recorder.state.value}")
    }

    private val whole = RecMeta("s", "Station", emptyList(), wholeOnly = true)

    // D-226: "whole song" is the default, and many stations never send a title
    @Test fun `a whole song of a station without titles is recorded from this moment, and it is said`() {
        val headers = mapOf("Content-Type" to listOf("audio/mpeg"), "icy-br" to listOf("128"))
        val audio = ByteArray(FRAME.size * 400) { FRAME[it % FRAME.size] }
        recorder.tap.onOpen(headers, "http://radio.test/plain").send(audio)
        recorder.toggle(whole)
        val s = waitForState("it records") { it.recording }
        assertEquals(UiText.res(R.string.rec_no_titles), s.message)
    }

    @Test fun `waiting ends when the station turns out to send only its name`() {
        val connection = open()
        val bytes = stream("Station all day")
        connection.send(bytes, 0, 200_000)
        recorder.toggle(whole)
        waitForState("it waits for the next song") { it.armed && !it.recording }
        ShadowSystemClock.advanceBy(Duration.ofMinutes(8))
        connection.send(bytes, 200_000, 220_000)
        val s = waitForState("it records") { it.recording && !it.armed }
        assertEquals(UiText.res(R.string.rec_no_titles), s.message)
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
