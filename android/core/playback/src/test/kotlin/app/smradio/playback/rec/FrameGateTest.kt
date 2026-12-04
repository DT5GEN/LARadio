package app.smradio.playback.rec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

/** A file must begin with a whole audio frame: bytes are held back until one is found (moved out of TrackRecorder, D-133). */
class FrameGateTest {
    private val ogg = "OggS".toByteArray() + byteArrayOf(0, 7, 7)

    @Test fun `the half frame in front is dropped`() {
        val g = FrameGate("ogg")
        val out = ByteArrayOutputStream()
        g.write(byteArrayOf(9, 9, 9), 0, 3) { b, o, n -> out.write(b, o, n) }
        assertEquals(0, out.size())
        g.write(ogg, 0, ogg.size) { b, o, n -> out.write(b, o, n) }
        assertArrayEquals(ogg, out.toByteArray())
        assertEquals(3, g.skipped)
    }

    @Test fun `after the first frame everything goes straight through`() {
        val g = FrameGate("ogg")
        val out = ByteArrayOutputStream()
        g.write(ogg, 0, ogg.size) { b, o, n -> out.write(b, o, n) }
        g.write(byteArrayOf(1, 2), 0, 2) { b, o, n -> out.write(b, o, n) }
        assertArrayEquals(ogg + byteArrayOf(1, 2), out.toByteArray())
    }

    @Test fun `no frame found by the end — what was held back is kept as it is`() {
        val g = FrameGate("ogg")
        val out = ByteArrayOutputStream()
        g.write(byteArrayOf(1, 2, 3), 0, 3) { b, o, n -> out.write(b, o, n) }
        g.flush { b, o, n -> out.write(b, o, n) }
        assertArrayEquals(byteArrayOf(1, 2, 3), out.toByteArray())
    }

    @Test fun `an unknown format is not held back at all`() {
        val g = FrameGate("wav")
        val out = ByteArrayOutputStream()
        g.write(byteArrayOf(1, 2, 3), 0, 3) { b, o, n -> out.write(b, o, n) }
        assertEquals(3, out.size())
    }
}
