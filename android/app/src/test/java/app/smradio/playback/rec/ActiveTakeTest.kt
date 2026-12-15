package app.smradio.playback.rec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The song being written into a file: it begins at a whole frame, and its size counts what reached the file. */
class ActiveTakeTest {
    private val ogg = "OggS".toByteArray() + byteArrayOf(0, 7, 7)
    private val file = ByteArrayOutputStream()

    private fun take(title: String? = "Rihanna - Umbrella", ext: String = "ogg") =
        ActiveTake(file, title, partial = false, kind = RecPress.Kind.SONG, startedAt = 0L, meta = null, close = { null }, ext = ext)

    @Test fun `the file begins at the first whole frame and counts only what it got`() {
        val t = take()
        val half = byteArrayOf(9, 9, 9)
        t.write(half, 0, half.size)
        assertEquals(0L, t.bytes)
        t.write(ogg, 0, ogg.size)
        t.write(byteArrayOf(1, 2), 0, 2)
        assertArrayEquals(ogg + byteArrayOf(1, 2), file.toByteArray())
        assertEquals(ogg.size + 2L, t.bytes)
        assertEquals(3, t.skipped)
    }

    @Test fun `what is still held back goes to the file before it is closed`() {
        val t = take()
        t.write(byteArrayOf(1, 2, 3), 0, 3)
        t.flushPending()
        assertArrayEquals(byteArrayOf(1, 2, 3), file.toByteArray())
        assertEquals(3L, t.bytes)
    }

    @Test fun `a part of a bigger read is written`() {
        val t = take(ext = "wav")
        t.write(byteArrayOf(0, 1, 2, 3, 4), 1, 3)
        assertArrayEquals(byteArrayOf(1, 2, 3), file.toByteArray())
    }

    @Test fun `the song heard at the start is the file title unless told otherwise`() {
        assertEquals("Rihanna - Umbrella", take().song)
        val renamed = ActiveTake(file, "Запись с 21:05", false, RecPress.Kind.SONG, 0L, null, { null }, "ogg", song = "Rihanna - Umbrella")
        assertEquals("Rihanna - Umbrella", renamed.song)
        assertNull(take().expectedMs)
    }
}
