package app.smradio.playback.rec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The rolling buffer of the last minutes of a station, with "a new title here" marks (moved out of TrackRecorder, D-133). */
class StreamBufferTest {
    private fun bytes(n: Int, v: Int = 1) = ByteArray(n) { v.toByte() }

    @Test fun `bytes are counted across small chunks and copied back by position`() {
        val b = StreamBuffer(chunkSize = 4, keepMs = 60_000, maxBytes = 1_000)
        b.append(byteArrayOf(1, 2, 3, 4, 5, 6), 0, 6, now = 0)
        b.append(byteArrayOf(7, 8, 9), 0, 3, now = 10)
        assertEquals(9L, b.total)
        val out = ByteArrayOutputStream()
        b.copy(2, 7) { a, o, n -> out.write(a, o, n) }
        assertArrayEquals(byteArrayOf(3, 4, 5, 6, 7), out.toByteArray())
    }

    @Test fun `old audio is dropped by age, and marks before the kept audio go too`() {
        val b = StreamBuffer(chunkSize = 4, keepMs = 1_000, maxBytes = 1_000)
        b.mark("first", fromStart = false, music = true)
        b.append(bytes(4), 0, 4, now = 0)
        b.mark("second", fromStart = true, music = true)
        b.append(bytes(4), 0, 4, now = 500)
        b.mark("third", fromStart = true, music = true)
        b.append(bytes(4), 0, 4, now = 2_000)
        assertEquals(8L, b.start)
        // "third" begins exactly where the kept audio begins, so "second" (and "first") are no longer needed
        assertEquals(listOf("third"), b.marks.map { it.title })
    }

    @Test fun `old audio is dropped by size too`() {
        val b = StreamBuffer(chunkSize = 4, keepMs = 60_000, maxBytes = 8)
        repeat(4) { b.append(bytes(4), 0, 4, now = it.toLong()) }
        assertTrue(b.total - b.start <= 12)
        assertEquals(16L, b.total)
    }

    @Test fun `audio from keepFrom on stays, however old or big it is`() {
        val b = StreamBuffer(chunkSize = 4, keepMs = 1_000, maxBytes = 8)
        repeat(5) { b.append(bytes(4), 0, 4, now = it.toLong(), keepFrom = 9) }
        // an hour later the player still has not played the byte 9
        b.append(bytes(4), 0, 4, now = 3_600_000, keepFrom = 9)
        assertEquals("the piece with the byte 9 stays whole", 8L, b.start)
        b.append(bytes(4), 0, 4, now = 3_600_001, keepFrom = 20)
        assertEquals("heard audio goes as before", 20L, b.start)
    }

    @Test fun `the byte rate is measured over 30 seconds or more, otherwise the fallback`() {
        val b = StreamBuffer(chunkSize = 1_000, keepMs = 600_000, maxBytes = 10_000_000)
        assertEquals(16_000.0, b.bytesPerSec(now = 0, fallback = 16_000.0), 0.1)
        b.append(bytes(1_000), 0, 1_000, now = 0)
        b.append(bytes(1_000), 0, 1_000, now = 1_000)
        // the newest chunk at least 30 s old (started at 1 s, at byte 1000): 1000 bytes in 39 s
        assertEquals(1_000 / 39.0, b.bytesPerSec(now = 40_000, fallback = 16_000.0), 0.1)
    }

    @Test fun `clear forgets everything`() {
        val b = StreamBuffer(chunkSize = 4, keepMs = 60_000, maxBytes = 1_000)
        b.append(bytes(4), 0, 4, now = 0)
        b.mark("x", fromStart = true, music = true)
        b.clear()
        assertTrue(b.isEmpty)
        assertTrue(b.marks.isEmpty())
        assertEquals(b.total, b.start)
    }
}
