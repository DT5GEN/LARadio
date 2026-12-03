package app.smradio.share

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Writes the title and artist into an MP4 audio file (.m4a) as iTunes tags (moov/udta/meta/ilst ©nam, ©ART),
 * which Telegram and music players show. Only the moov box grows; when it sits before the audio (mdat), the chunk
 * offsets (stco/co64) are moved by the same number of bytes, so the audio itself is never rewritten.
 */
object Mp4Tags {
    private val CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "edts", "dinf", "udta")

    fun write(file: ByteArray, title: String, artist: String?): ByteArray {
        val boxes = topLevel(file)
        val moov = boxes.firstOrNull { it.type == "moov" } ?: return file
        val mdat = boxes.firstOrNull { it.type == "mdat" }
        val tags = udta(title, artist)
        val grow = tags.size
        val newMoov = ByteArray(moov.size + grow)
        System.arraycopy(file, moov.start, newMoov, 0, moov.size)
        System.arraycopy(tags, 0, newMoov, moov.size, grow)
        ByteBuffer.wrap(newMoov).putInt(0, moov.size + grow)
        if (mdat != null && moov.start < mdat.start) shiftChunkOffsets(newMoov, 8, moov.size, grow.toLong())
        return file.copyOfRange(0, moov.start) + newMoov + file.copyOfRange(moov.start + moov.size, file.size)
    }

    private class Box(val type: String, val start: Int, val size: Int)

    private fun topLevel(b: ByteArray): List<Box> {
        val out = ArrayList<Box>()
        var p = 0
        while (p + 8 <= b.size) {
            var size = ByteBuffer.wrap(b, p, 4).int.toLong() and 0xFFFFFFFFL
            if (size == 1L) size = ByteBuffer.wrap(b, p + 8, 8).long
            if (size == 0L) size = (b.size - p).toLong()
            if (size < 8 || p + size > b.size) break
            out += Box(String(b, p + 4, 4, Charsets.ISO_8859_1), p, size.toInt())
            p += size.toInt()
        }
        return out
    }

    /** Adds [delta] to every chunk offset inside the boxes found in [b] between [from] and [to]. */
    private fun shiftChunkOffsets(b: ByteArray, from: Int, to: Int, delta: Long) {
        var p = from
        val buf = ByteBuffer.wrap(b)
        while (p + 8 <= to) {
            val size = buf.getInt(p)
            if (size < 8 || p + size > to) return
            when (val type = String(b, p + 4, 4, Charsets.ISO_8859_1)) {
                in CONTAINERS -> shiftChunkOffsets(b, p + 8, p + size, delta)
                "stco" -> {
                    val n = buf.getInt(p + 12)
                    for (i in 0 until n) {
                        val at = p + 16 + i * 4
                        buf.putInt(at, ((buf.getInt(at).toLong() and 0xFFFFFFFFL) + delta).toInt())
                    }
                }
                "co64" -> {
                    val n = buf.getInt(p + 12)
                    for (i in 0 until n) {
                        val at = p + 16 + i * 8
                        buf.putLong(at, buf.getLong(at) + delta)
                    }
                }
                else -> if (type.isEmpty()) return
            }
            p += size
        }
    }

    private fun udta(title: String, artist: String?): ByteArray {
        val items = ArrayList<ByteArray>()
        items += tag("\u00A9nam", title)
        if (!artist.isNullOrBlank()) items += tag("\u00A9ART", artist)
        // hdlr: version/flags, pre_defined, handler "mdir", reserved "appl" + 8 zero bytes, empty name
        val hdlr = box("hdlr", ByteArray(8) + "mdir".latin1() + "appl".latin1() + ByteArray(9))
        val meta = box("meta", ByteArray(4) + hdlr + box("ilst", *items.toTypedArray()))
        return box("udta", meta)
    }

    /** One iTunes item: its box holds a "data" box of type 1 (UTF-8 text). */
    private fun tag(name: String, value: String): ByteArray =
        box(name, box("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + value.toByteArray(Charsets.UTF_8)))

    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
        return ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(type.latin1()).put(body).array()
    }

    private fun String.latin1() = toByteArray(Charsets.ISO_8859_1)
}
