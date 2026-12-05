package app.smradio.playback.rec

import app.smradio.playback.rec.HlsBytes.privFrame
import app.smradio.playback.rec.HlsBytes.tag
import app.smradio.playback.rec.HlsBytes.textFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The ID3 tags HLS stations put in front of their segments: length and text frames. */
class Id3TagTest {
    @Test fun `the length covers the header and the body`() {
        val t = tag(textFrame("TIT2", "Song"), padding = 20)
        assertEquals(t.size, Id3Tag.length(t + ByteArray(5), 0, t.size + 5))
    }

    @Test fun `no tag gives zero`() = assertEquals(0, Id3Tag.length(HlsBytes.adts(20), 0, 20))

    @Test fun `fewer than ten bytes of a tag is not enough to tell`() {
        val t = tag(textFrame("TIT2", "Song"))
        assertEquals(-1, Id3Tag.length(t, 0, 6))
    }

    @Test fun `utf-8 frames of a v2_4 tag are read`() {
        val f = Id3Tag.textFrames(tag(textFrame("TIT2", "Группа крови", version = 4), textFrame("TPE1", "Кино", version = 4), version = 4))
        assertEquals("Группа крови", f["TIT2"])
        assertEquals("Кино", f["TPE1"])
    }

    @Test fun `utf-16 and latin-1 frames of a v2_3 tag are read`() {
        val f = Id3Tag.textFrames(tag(textFrame("TIT2", "Jóga", encoding = 1), textFrame("TPE1", "Björk", encoding = 0)))
        assertEquals("Jóga", f["TIT2"])
        assertEquals("Björk", f["TPE1"])
    }

    @Test fun `non-text frames and padding are skipped`() {
        val f = Id3Tag.textFrames(tag(privFrame(), textFrame("TIT2", "After PRIV"), padding = 64))
        assertEquals(mapOf("TIT2" to "After PRIV"), f)
    }

    @Test fun `a broken tag gives what was read before the damage`() {
        val t = tag(textFrame("TIT2", "Good"), textFrame("TPE1", "Cut off"))
        val f = Id3Tag.textFrames(t.copyOf(t.size - 4))
        assertEquals("Good", f["TIT2"])
        assertNull(f["TPE1"])
    }
}
