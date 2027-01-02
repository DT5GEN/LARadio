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

    /** D-286: what the display says about the stream */
    @Test fun `the stream is known from the catalogue, then from the station, then from its frames`() {
        recorder.onStationChanged("a")
        recorder.onStreamChosen("http://radio.test/stream", 64)
        assertEquals(AirStream("", 64), recorder.air.value)
        val c = recorder.tap.onOpen(mapOf("Content-Type" to listOf("audio/mpeg")), "http://radio.test/stream")
        assertEquals("the real codec", AirStream("MP3", 64), recorder.air.value)
        val bytes = ByteArray(FRAME.size * 2_000) { FRAME[it % FRAME.size] }
        for (k in 0 until 20) { c.send(bytes, k * FRAME.size * 100, (k + 1) * FRAME.size * 100); ShadowSystemClock.advanceBy(Duration.ofSeconds(2)) }
        assertEquals(AirStream("MP3", 128), recorder.air.value)
        // the same stream chosen once more does not go back to the catalogue
        recorder.onStreamChosen("http://radio.test/stream", 64)
        assertEquals(AirStream("MP3", 128), recorder.air.value)
        // another station: nothing of the one before
        recorder.onStationChanged("b")
        recorder.onStreamChosen("http://radio.test/other", 0)
        assertEquals(AirStream("", 0), recorder.air.value)
        recorder.tap.onOpen(mapOf("Content-Type" to listOf("audio/aacp"), "icy-br" to listOf("96,96")), "http://radio.test/other")
        assertEquals(AirStream("AAC", 96), recorder.air.value)
    }

    @Test fun `a station of HLS shows its real codec and a counted bitrate`() {
        recorder.onStationChanged("hls")
        recorder.onStreamChosen("http://hls.test/live/playlist.m3u8", 0)
        recorder.tap.onOpen(mapOf("Content-Type" to listOf("application/vnd.apple.mpegurl")), "http://hls.test/live/playlist.m3u8")
        assertEquals("nothing is made up", AirStream("", 0), recorder.air.value)
        // ADTS, 44.1 kHz, 186 bytes a frame: 64 kbps; six seconds a segment
        val n = 186
        val frame = ByteArray(n).also { it[0] = 0xFF.toByte(); it[1] = 0xF1.toByte(); it[2] = 0x50; it[3] = 0x80.toByte(); it[4] = (n shr 3).toByte(); it[5] = ((n and 7 shl 5) or 0x1F).toByte(); it[6] = 0xFC.toByte() }
        fun segment(k: Int, folder: String) = recorder.tap.onOpen(mapOf("Content-Type" to listOf("audio/aac")), "http://hls.test/live/$folder/$k.aac").let { it.send(ByteArray(n * 258) { i -> frame[i % n] }); it.onClose(); ShadowSystemClock.advanceBy(Duration.ofSeconds(6)) }
        for (k in 1..3) segment(k, "a")
        assertEquals(AirStream("AAC", 64), recorder.air.value)
        for (k in 4..6) segment(k, "b")
        assertEquals("another variant of the same sound", AirStream("AAC", 64), recorder.air.value)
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

    // ---- D-282: from the buffer REC never saves another song than the one that is heard

    private val store = RecordingStore(context)
    private val mine = TrackRecorder(context, store, OkHttpClient())

    /** far behind the air after a pause, in the first of [titles] */
    private fun behind(vararg titles: String, ahead: Long = 130_000) {
        mine.tap.onOpen(mapOf("Content-Type" to listOf("audio/mpeg"), "icy-metaint" to listOf("$METAINT"), "icy-br" to listOf("128")), "http://radio.test/stream").send(stream(*titles))
        mine.aheadMs = ahead; mine.behindMs = ahead; mine.onHeard(titles[0])
        DebugLog.clear()
    }

    private fun waitMine(what: String, match: (RecState) -> Boolean): RecState {
        repeat(200) { mine.state.value.let { if (match(it)) return it }; Thread.sleep(20) }
        throw AssertionError("$what: ${mine.state.value}")
    }

    private fun waitTakes(n: Int) { repeat(200) { if (store.items.value.size == n && !mine.state.value.recording) return; Thread.sleep(20) }; throw AssertionError("$n takes: ${takes()}") }
    private fun said() = DebugLog.recent(500).map { it.msg }

    private fun takes() = store.items.value.map { Triple(it.artist, it.title, it.partial) }

    @Test fun `from the buffer a song without its beginning is not saved and the next one is not either`() {
        behind("Masterboy - Mr Feeling", "Total - In the eyes", "Artist - Song C")
        mine.toggle(whole)
        val s = waitMine("it is refused") { it.refusedAt != null }
        assertEquals(UiText.res(R.string.rec_not_whole), s.message)
        assertTrue(!s.recording && !s.armed && takes().isEmpty())
        val vibrator = org.robolectric.Shadows.shadowOf(context.getSystemService(android.os.Vibrator::class.java))
        assertEquals("two bumps", listOf(0L, 60L, 110L, 60L), vibrator.pattern.toList())
        // the second press takes what there is of it, and nothing of the next one
        mine.toggle(whole)
        waitTakes(1)
        assertTrue("without the kind of the file", said().any { it.endsWith(": Masterboy - Mr Feeling") })
        assertEquals(listOf(Triple("Masterboy", "Mr Feeling", true)), takes())
        assertTrue("about a minute", store.items.value.single().sizeBytes in 900_000L..970_000L)
        // the next song is heard: it is whole
        mine.aheadMs = 90_000; mine.behindMs = 90_000; mine.onHeard("Total - In the eyes")
        mine.toggle(whole)
        waitTakes(2)
        assertEquals(setOf(Triple("Masterboy", "Mr Feeling", true), Triple("Total", "In the eyes", false)), takes().toSet())
    }

    @Test fun `the second press is about the same song`() {
        behind("Masterboy - Mr Feeling", "Total - In the eyes", "Artist - Song C")
        mine.toggle(whole); waitMine("it is refused") { it.refusedAt != null }
        mine.aheadMs = 90_000; mine.onHeard("Total - In the eyes")
        mine.toggle(whole)
        waitTakes(1)
        assertEquals(listOf(Triple("Total", "In the eyes", false)), takes())
    }

    @Test fun `after the answer has gone a press asks again`() {
        behind("Masterboy - Mr Feeling", "Total - In the eyes", "Artist - Song C")
        mine.toggle(whole); val first = waitMine("it is refused") { it.refusedAt != null }.refusedAt
        ShadowSystemClock.advanceBy(Duration.ofSeconds(60))
        mine.toggle(whole)
        waitMine("again") { it.refusedAt != null && it.refusedAt != first }
        assertTrue(takes().isEmpty())
    }

    @Test fun `from the buffer a jingle does not save the song after it`() {
        behind("text=\"Advert\" song_spot=\"T\"", "Total - In the eyes", "Artist - Song C")
        mine.toggle(whole)
        assertEquals(UiText.res(R.string.rec_not_a_song), waitMine("it is refused") { it.refusedAt != null }.message)
        assertTrue(takes().isEmpty())
    }

    @Test fun `on the air the next song that has just come is the one waited for`() {
        behind("Masterboy - Mr Feeling", "Total - In the eyes", ahead = 70_000); mine.behindMs = 0
        mine.toggle(whole)
        val s = waitMine("it records") { it.recording }
        assertEquals("Total - In the eyes", s.title); assertEquals(UiText.res(R.string.rec_arm_song_started), s.message); assertEquals(null, s.refusedAt)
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
