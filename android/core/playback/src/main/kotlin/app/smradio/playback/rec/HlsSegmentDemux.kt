package app.smradio.playback.rec

import java.io.ByteArrayOutputStream

/**
 * One HLS segment in, the station's audio and its ID3 titles out. Two kinds of segment are understood:
 *  - packed audio (iHeart and most radio CDNs): ID3 tags, then plain ADTS AAC or MP3 frames;
 *  - MPEG-TS: the audio and the ID3 metadata travel in their own elementary streams.
 * Anything else (fragmented MP4) gives no audio and [format] stays null. Bytes may arrive in any pieces.
 */
class HlsSegmentDemux {
    enum class Format { AAC, MP3 }

    /** what the audio is, known after its first bytes; null for a container that is not understood */
    var format: Format? = null
        private set

    private enum class Mode { DETECT, LEADING, AUDIO, TS, IGNORED }

    private var mode = Mode.DETECT
    /** packed audio: bytes in front of the audio (tags), until it is clear where the audio starts */
    private val lead = ByteArrayOutputStream()

    // MPEG-TS
    private val packet = ByteArray(TS_PACKET)
    private var packetHave = 0
    private var pmtPid = -1
    private var audioPid = -1
    private var id3Pid = -1
    private val id3Pes = ByteArrayOutputStream()

    fun feed(b: ByteArray, off: Int, n: Int, audio: (ByteArray, Int, Int) -> Unit, tags: (Map<String, String>) -> Unit) {
        if (n <= 0) return
        if (mode == Mode.DETECT) mode = if (b[off] == SYNC) Mode.TS else Mode.LEADING
        when (mode) {
            Mode.LEADING -> leading(b, off, n, audio, tags)
            Mode.AUDIO -> audio(b, off, n)
            Mode.TS -> ts(b, off, n, audio, tags)
            Mode.DETECT, Mode.IGNORED -> Unit
        }
    }

    /** The segment is over: a metadata PES still being collected is read now. */
    fun finish(tags: (Map<String, String>) -> Unit) {
        if (mode == Mode.TS) flushId3(tags)
    }

    // ------------------------------------------------------------------ packed audio

    private fun leading(b: ByteArray, off: Int, n: Int, audio: (ByteArray, Int, Int) -> Unit, tags: (Map<String, String>) -> Unit) {
        lead.write(b, off, n)
        var buf = lead.toByteArray()
        var p = 0
        while (true) {
            val left = buf.size - p
            val len = Id3Tag.length(buf, p, left)
            if (len < 0 || len > left) break // a tag that has not fully arrived
            if (len > 0) {
                val frames = Id3Tag.textFrames(buf.copyOfRange(p, p + len))
                if (frames.isNotEmpty()) tags(frames)
                p += len
                continue
            }
            if (left < 2) break
            format = formatOf(buf[p], buf[p + 1])
            mode = if (format == null) Mode.IGNORED else Mode.AUDIO
            if (format != null) audio(buf, p, left)
            p = buf.size
            break
        }
        lead.reset()
        if (mode == Mode.LEADING && p < buf.size) lead.write(buf, p, buf.size - p)
    }

    private fun formatOf(b0: Byte, b1: Byte): Format? {
        if (b0 != 0xFF.toByte()) return null
        val x = b1.toInt() and 0xFF
        return when {
            x and 0xF6 == 0xF0 -> Format.AAC
            x and 0xE0 == 0xE0 && x and 0x06 != 0 -> Format.MP3
            else -> null
        }
    }

    // ------------------------------------------------------------------ MPEG-TS

    private fun ts(b: ByteArray, off: Int, n: Int, audio: (ByteArray, Int, Int) -> Unit, tags: (Map<String, String>) -> Unit) {
        var i = off
        val end = off + n
        while (i < end) {
            val k = minOf(TS_PACKET - packetHave, end - i)
            System.arraycopy(b, i, packet, packetHave, k)
            packetHave += k
            i += k
            if (packetHave == TS_PACKET) {
                packetHave = 0
                if (packet[0] == SYNC) onPacket(audio, tags)
            }
        }
    }

    private fun onPacket(audio: (ByteArray, Int, Int) -> Unit, tags: (Map<String, String>) -> Unit) {
        val start = packet[1].toInt() and 0x40 != 0
        val pid = (packet[1].toInt() and 0x1F shl 8) or (packet[2].toInt() and 0xFF)
        val afc = packet[3].toInt() shr 4 and 0x03
        if (afc and 0x01 == 0) return // no payload
        var p = 4
        if (afc == 3) p += 1 + (packet[4].toInt() and 0xFF)
        if (p >= TS_PACKET) return
        when (pid) {
            0 -> if (start) pat(p)
            pmtPid -> if (start) pmt(p)
            audioPid -> {
                if (start) p = pesPayload(p) ?: return
                if (p < TS_PACKET) audio(packet, p, TS_PACKET - p)
            }
            id3Pid -> {
                if (start) {
                    flushId3(tags)
                    p = pesPayload(p) ?: return
                }
                if (p < TS_PACKET) id3Pes.write(packet, p, TS_PACKET - p)
            }
        }
    }

    /** Where the elementary data starts after the PES header at [p], or null when it is not a PES header. */
    private fun pesPayload(p: Int): Int? {
        if (p + 9 > TS_PACKET || packet[p].toInt() != 0 || packet[p + 1].toInt() != 0 || packet[p + 2].toInt() != 1) return null
        return p + 9 + (packet[p + 8].toInt() and 0xFF)
    }

    /** The table that starts at [p] (after the pointer field): its body from the 8-byte section header to the CRC. */
    private fun section(p: Int): IntRange? {
        val t = p + 1 + (packet[p].toInt() and 0xFF)
        if (t + 8 > TS_PACKET) return null
        val len = (packet[t + 1].toInt() and 0x0F shl 8) or (packet[t + 2].toInt() and 0xFF)
        val last = minOf(t + 3 + len - 4, TS_PACKET) // the CRC is not read
        return (t + 8) until last
    }

    private fun pat(p: Int) {
        val body = section(p) ?: return
        var i = body.first
        while (i + 4 <= body.last + 1) {
            val program = (packet[i].toInt() and 0xFF shl 8) or (packet[i + 1].toInt() and 0xFF)
            if (program != 0) { pmtPid = (packet[i + 2].toInt() and 0x1F shl 8) or (packet[i + 3].toInt() and 0xFF); return }
            i += 4
        }
    }

    private fun pmt(p: Int) {
        val body = section(p) ?: return
        if (body.first + 4 > TS_PACKET) return
        var i = body.first + 4 + ((packet[body.first + 2].toInt() and 0x0F shl 8) or (packet[body.first + 3].toInt() and 0xFF))
        while (i + 5 <= body.last + 1) {
            val type = packet[i].toInt() and 0xFF
            val pid = (packet[i + 1].toInt() and 0x1F shl 8) or (packet[i + 2].toInt() and 0xFF)
            val info = (packet[i + 3].toInt() and 0x0F shl 8) or (packet[i + 4].toInt() and 0xFF)
            when {
                type == TYPE_ADTS && audioPid < 0 -> { audioPid = pid; format = Format.AAC }
                (type == TYPE_MPEG1 || type == TYPE_MPEG2) && audioPid < 0 -> { audioPid = pid; format = Format.MP3 }
                type == TYPE_ID3 -> id3Pid = pid
            }
            i += 5 + info
        }
    }

    private fun flushId3(tags: (Map<String, String>) -> Unit) {
        if (id3Pes.size() == 0) return
        val data = id3Pes.toByteArray()
        id3Pes.reset()
        val len = Id3Tag.length(data, 0, data.size)
        if (len <= 0 || len > data.size) return
        val frames = Id3Tag.textFrames(data.copyOf(len))
        if (frames.isNotEmpty()) tags(frames)
    }

    private companion object {
        const val TS_PACKET = 188
        const val SYNC = 0x47.toByte()
        const val TYPE_MPEG1 = 0x03
        const val TYPE_MPEG2 = 0x04
        const val TYPE_ADTS = 0x0F
        const val TYPE_ID3 = 0x15
    }
}
