package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phone log of 16.12 (D-162): Хіт ФМ, 128 kbps MP3, the "road" buffer. The player filled up during a long pause,
 * the download stood still from about 19:46 to 19:52, then a minute of audio came at once. REC at 19:52:33 saved
 * «Тримай», while the player, 649 s behind the broadcast, was still on «Листопад».
 */
class RecAfterPauseTest {
    private val keepMs = 15 * 60_000L
    private val maxBytes = 40L * 1024 * 1024
    private val buf = StreamBuffer(32 * 1024, keepMs, maxBytes)
    private val clock = StreamClock()
    private val frame = MpegBytes.frame128()
    private var carried = 0L

    private fun at(min: Int, sec: Int) = (min * 60 + sec) * 1_000L
    private fun place(aheadSec: Int) = ListeningPlace.find(buf, aheadSec * 1_000L, clock.bytesPerSec() ?: 16_000.0, "Без обмежень - Листопад")

    /** One second of the station: 16 000 bytes of whole and cut frames, the way the recorder gets them. */
    private fun second(now: Long, aheadSec: Int) {
        val b = ByteArray(16_000) { frame[((carried + it) % frame.size).toInt()] }
        carried += b.size
        clock.feed(RecFormat.MP3, b, 0, b.size)
        val keep = place(aheadSec).keepFrom(maxBehind = 16_000L * keepMs / 1_000, total = buf.total, maxBytes = maxBytes)
        buf.append(b, 0, b.size, now, keep)
    }

    private fun replayTheLog() {
        buf.mark("Без обмежень - Листопад", fromStart = true, music = true)
        for (now in at(34, 43) until at(46, 15) step 1_000) {
            if (now == at(38, 23)) buf.mark("Jerry Heil & Yarmak - З якого ти поверху неба", fromStart = true, music = true)
            if (now == at(42, 11)) buf.mark("Христина Соловій - Тримай", fromStart = true, music = true)
            if (now == at(45, 35)) buf.mark("GROSU - Мій рай", fromStart = true, music = true)
            second(now, aheadSec = ((now - at(36, 0)) / 1_000).toInt().coerceIn(0, 600))
        }
        repeat(60) { second(at(52, 19), aheadSec = 600) }
        for (now in at(52, 20)..at(52, 33) step 1_000) second(now, aheadSec = 649)
    }

    @Test fun `the bitrate is the stream's own, the stall does not lower it`() {
        replayTheLog()
        assertEquals(16_000.0, clock.bytesPerSec()!!, 1.0)
    }

    @Test fun `REC takes the song that is heard, not the one near the live edge`() {
        replayTheLog()
        val p = place(aheadSec = 649)
        assertEquals("Без обмежень - Листопад", p.mark?.title)
        assertEquals("Jerry Heil & Yarmak - З якого ти поверху неба", p.next?.title)
        assertEquals(buf.total - 649 * 16_000L, p.abs)
    }

    @Test fun `the bitrate alone finds the same song`() {
        replayTheLog()
        assertEquals("Без обмежень - Листопад", ListeningPlace.find(buf, 649_000L, clock.bytesPerSec()!!, null).mark?.title)
    }

    @Test fun `the heard song is still whole in the buffer, older than 15 minutes as it is`() {
        replayTheLog()
        assertTrue("start ${buf.start}", buf.start <= place(aheadSec = 649).mark!!.absPos)
    }
}
