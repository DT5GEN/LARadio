package app.smradio.playback

import app.smradio.playback.rec.FrameSync
import org.junit.Assert.assertEquals
import org.junit.Test

class FrameSyncTest {
    /** An ADTS frame of [len] bytes: valid header, zero payload. */
    private fun adts(len: Int): ByteArray = ByteArray(len).also {
        it[0] = 0xFF.toByte()
        it[1] = 0xF1.toByte()
        it[2] = 0x50
        it[3] = (0x80 or ((len shr 11) and 3)).toByte()
        it[4] = ((len shr 3) and 0xFF).toByte()
        it[5] = (((len and 7) shl 5) or 0x1F).toByte()
        it[6] = 0xFC.toByte()
    }

    @Test fun `aac starts at the first confirmed frame`() {
        val data = ByteArray(5) { 0x11 } + adts(100) + adts(100) + adts(100)
        assertEquals(5, FrameSync.find("aac", data, data.size))
    }

    @Test fun `a lone frame cannot be confirmed yet`() {
        val data = ByteArray(5) { 0x11 } + adts(100)
        assertEquals(-1, FrameSync.find("aac", data, data.size))
    }

    @Test fun `data without frames gives up`() {
        val data = ByteArray(300) { 0x11 }
        assertEquals(-1, FrameSync.find("aac", data, data.size))
    }

    @Test fun `ogg starts at the capture pattern`() {
        val data = byteArrayOf(1, 2, 3, 'O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte(), 0, 9)
        assertEquals(3, FrameSync.find("ogg", data, data.size))
    }

    @Test fun `unknown formats are kept whole`() {
        assertEquals(0, FrameSync.find("wav", ByteArray(10), 10))
    }
}
