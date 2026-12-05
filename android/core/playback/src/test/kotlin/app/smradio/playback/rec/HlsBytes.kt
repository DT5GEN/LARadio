package app.smradio.playback.rec

import java.io.ByteArrayOutputStream

/** Builders of the bytes an HLS station sends: ID3 tags, ADTS frames, MPEG-TS packets. */
internal object HlsBytes {
    private fun syncsafe(n: Int) = byteArrayOf((n shr 21 and 0x7F).toByte(), (n shr 14 and 0x7F).toByte(), (n shr 7 and 0x7F).toByte(), (n and 0x7F).toByte())
    private fun plain(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())

    /** A text frame: [encoding] 0 latin-1, 1 UTF-16 with BOM, 3 UTF-8. */
    fun textFrame(id: String, text: String, version: Int = 3, encoding: Int = 3): ByteArray {
        val body = when (encoding) {
            0 -> text.toByteArray(Charsets.ISO_8859_1)
            1 -> byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
            else -> text.toByteArray(Charsets.UTF_8)
        }
        val payload = byteArrayOf(encoding.toByte()) + body
        val size = if (version == 4) syncsafe(payload.size) else plain(payload.size)
        return id.toByteArray(Charsets.US_ASCII) + size + byteArrayOf(0, 0) + payload
    }

    /** The timestamp every HLS packed-audio segment starts with. */
    fun privFrame(version: Int = 3): ByteArray {
        val payload = "com.apple.streaming.transportStreamTimestamp".toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0)
        val size = if (version == 4) syncsafe(payload.size) else plain(payload.size)
        return "PRIV".toByteArray(Charsets.US_ASCII) + size + byteArrayOf(0, 0) + payload
    }

    fun tag(vararg frames: ByteArray, version: Int = 3, padding: Int = 0): ByteArray {
        val body = frames.fold(ByteArray(0)) { a, f -> a + f } + ByteArray(padding)
        return "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(version.toByte(), 0, 0) + syncsafe(body.size) + body
    }

    /** One ADTS frame of [size] bytes in total (header included), 44.1 kHz: 1024 samples. */
    fun adts(size: Int, fill: Int = 0x11): ByteArray {
        val h = byteArrayOf(
            0xFF.toByte(), 0xF1.toByte(),
            (0x40 or (4 shl 2) or 0).toByte(), // AAC LC, 44100 Hz, channel config high bit 0
            (0x80 or (size shr 11 and 0x03)).toByte(), // 2 channels
            (size shr 3 and 0xFF).toByte(),
            ((size and 0x07) shl 5 or 0x1F).toByte(),
            0xFC.toByte(), // one raw data block
        )
        return h + ByteArray(size - 7) { fill.toByte() }
    }

    fun mp3Frame(): ByteArray = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64) + ByteArray(413) { 0x22 }

    // ------------------------------------------------------------------ MPEG-TS

    const val PMT_PID = 0x1000
    const val AUDIO_PID = 0x101
    const val ID3_PID = 0x102

    private fun packet(pid: Int, start: Boolean, payload: ByteArray): ByteArray {
        require(payload.size <= 184)
        val out = ByteArrayOutputStream()
        out.write(0x47)
        out.write((if (start) 0x40 else 0) or (pid shr 8 and 0x1F))
        out.write(pid and 0xFF)
        if (payload.size == 184) {
            out.write(0x10)
        } else {
            // adaptation field of stuffing in front of the payload
            out.write(0x30)
            val afLen = 183 - payload.size
            out.write(afLen)
            if (afLen > 0) { out.write(0x00); repeat(afLen - 1) { out.write(0xFF) } }
        }
        out.write(payload)
        return out.toByteArray().also { check(it.size == 188) { "packet ${it.size}" } }
    }

    private fun section(tableId: Int, body: ByteArray): ByteArray {
        val len = body.size + 5 + 4 // after the length field: 5 header bytes, body, CRC
        return byteArrayOf(0, tableId.toByte(), (0xB0 or (len shr 8 and 0x0F)).toByte(), (len and 0xFF).toByte(), 0, 1, 0xC1.toByte(), 0, 0) +
            body + byteArrayOf(0, 0, 0, 0)
    }

    fun pat(): ByteArray = packet(0, true, section(0x00, byteArrayOf(0, 1, (0xE0 or (PMT_PID shr 8)).toByte(), (PMT_PID and 0xFF).toByte())))

    /** [audioType] 0x0F ADTS AAC, 0x03 MPEG audio; with an ID3 timed-metadata stream (0x15) when [id3]. */
    fun pmt(audioType: Int = 0x0F, id3: Boolean = true): ByteArray {
        fun es(type: Int, pid: Int) = byteArrayOf(type.toByte(), (0xE0 or (pid shr 8)).toByte(), (pid and 0xFF).toByte(), 0xF0.toByte(), 0)
        val body = byteArrayOf((0xE0 or (AUDIO_PID shr 8)).toByte(), (AUDIO_PID and 0xFF).toByte(), 0xF0.toByte(), 0) +
            es(audioType, AUDIO_PID) + (if (id3) es(0x15, ID3_PID) else ByteArray(0))
        return packet(PMT_PID, true, section(0x02, body))
    }

    private fun pes(streamId: Int, data: ByteArray): ByteArray =
        byteArrayOf(0, 0, 1, streamId.toByte(), 0, 0, 0x80.toByte(), 0x80.toByte(), 5, 0x21, 0, 1, 0, 1) + data

    /** A PES of [data] cut into packets of [pid]. */
    fun pesPackets(pid: Int, data: ByteArray, streamId: Int = 0xC0): ByteArray {
        val all = pes(streamId, data)
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < all.size) {
            val n = minOf(184, all.size - i)
            out.write(packet(pid, i == 0, all.copyOfRange(i, i + n)))
            i += n
        }
        return out.toByteArray()
    }
}
