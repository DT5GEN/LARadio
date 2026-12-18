package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where in the recorder's buffer the sound the listener hears now is (D-162). 1000 bytes = 1 s in these tests. */
class ListeningPlaceTest {
    private val buf = StreamBuffer(chunkSize = 1_000, keepMs = 3_600_000, maxBytes = 10_000_000)
    private fun play(sec: Int) = repeat(sec) { buf.append(ByteArray(1_000), 0, 1_000, now = 0) }
    private fun song(title: String, sec: Int) { buf.mark(title, fromStart = true, music = true); play(sec) }
    private fun at(aheadSec: Int, heard: String?) = ListeningPlace.find(buf, aheadSec * 1_000L, 1_000.0, heard)

    @Test fun `without a heard title the place is the edge minus what the player holds`() {
        song("A", 100); song("B", 100)
        val p = at(aheadSec = 150, heard = null)
        assertEquals(50_000L, p.abs)
        assertEquals("A", p.mark?.title)
        assertEquals("B", p.next?.title)
        assertEquals(ListeningPlace.How.RATE, p.how)
    }

    @Test fun `the heard title agrees - the place by the bitrate stays`() {
        song("A", 100); song("B", 100)
        val p = at(aheadSec = 150, heard = "A")
        assertEquals(50_000L, p.abs)
        assertEquals(ListeningPlace.How.TITLE_AGREES, p.how)
    }

    @Test fun `the heard title wins over the bitrate`() {
        song("A", 100); song("B", 100); song("C", 100)
        val p = at(aheadSec = 50, heard = "A")
        assertEquals("A", p.mark?.title)
        assertEquals("the last byte of A is the closest to the estimate", 99_999L, p.abs)
        assertEquals("C", p.byRate?.title)
        assertEquals(ListeningPlace.How.TITLE, p.how)
    }

    @Test fun `the same title twice - the one closer to the estimate`() {
        song("A", 100); song("B", 100); song("A", 100); song("C", 100)
        val p = at(aheadSec = 90, heard = "A")
        assertEquals(200_000L, p.mark?.absPos)
        assertEquals(299_999L, p.abs)
    }

    @Test fun `a heard title that has no mark leaves the estimate`() {
        song("A", 100)
        val p = at(aheadSec = 20, heard = "from another connection")
        assertEquals(80_000L, p.abs)
        assertEquals(ListeningPlace.How.TITLE_UNKNOWN, p.how)
    }

    @Test fun `before the first mark there is no song`() {
        play(50); song("A", 50)
        val p = at(aheadSec = 80, heard = null)
        assertNull(p.mark)
        assertEquals("A", p.next?.title)
    }

    @Test fun `the place never leaves the buffer`() {
        song("A", 10)
        assertEquals(0L, at(aheadSec = 500, heard = null).abs)
        assertEquals(10_000L, at(aheadSec = 0, heard = null).abs)
    }

    @Test fun `what is kept - from the beginning of the song heard now`() {
        song("A", 100); song("B", 100)
        assertEquals(100_000L, at(20, "B").keepFrom(maxBehind = 200_000, total = buf.total, maxBytes = 1_000_000))
    }

    @Test fun `a title that began too long ago does not hold the buffer`() {
        song("talk show", 500)
        assertEquals(450_000L, at(50, "talk show").keepFrom(maxBehind = 200_000, total = buf.total, maxBytes = 1_000_000))
    }

    @Test fun `over the size limit only what is not heard yet is kept`() {
        song("A", 500)
        assertEquals(450_000L, at(50, "A").keepFrom(maxBehind = 600_000, total = buf.total, maxBytes = 400_000))
    }
}
