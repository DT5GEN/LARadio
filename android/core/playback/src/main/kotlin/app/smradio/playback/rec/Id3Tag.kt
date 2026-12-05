package app.smradio.playback.rec

/**
 * ID3v2 tags as HLS stations send them: in front of every packed-audio segment and in the metadata stream of
 * MPEG-TS. Only what recording needs: the tag length and its text frames (TIT2 title, TPE1 artist).
 */
object Id3Tag {
    private const val HEADER = 10

    /** Length of the tag at [off] (header, body, footer); 0 when there is no tag; -1 when [n] < 10 bytes of one. */
    fun length(b: ByteArray, off: Int, n: Int): Int {
        if (!startsLikeTag(b, off, n)) return 0
        if (n < HEADER) return -1
        val footer = if (b[off + 5].toInt() and 0x10 != 0) HEADER else 0
        return HEADER + syncsafe(b, off + 6) + footer
    }

    /** Could the bytes at [off] be the start of a tag ("ID3", or the part of it that has arrived)? */
    fun startsLikeTag(b: ByteArray, off: Int, n: Int): Boolean {
        val magic = "ID3"
        for (i in 0 until minOf(3, n)) if (b[off + i].toInt().toChar() != magic[i]) return false
        return n > 0
    }

    /** Text frames of a whole tag: frame id → first value. A damaged tag gives what was read before the damage. */
    fun textFrames(tag: ByteArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (tag.size < HEADER || length(tag, 0, tag.size) <= 0) return out
        val version = tag[3].toInt()
        val end = minOf(tag.size, HEADER + syncsafe(tag, 6))
        var p = HEADER
        if (tag[5].toInt() and 0x40 != 0 && p + 4 <= end) {
            // extended header: v2.4 counts itself in a syncsafe size, v2.3 does not
            p += if (version >= 4) syncsafe(tag, p) else 4 + int32(tag, p)
        }
        val idLen = if (version == 2) 3 else 4
        val headLen = if (version == 2) 6 else 10
        while (p + headLen <= end) {
            if (tag[p].toInt() == 0) break // padding
            val id = String(tag, p, idLen, Charsets.ISO_8859_1)
            val size = when (version) {
                2 -> (tag[p + 3].u() shl 16) or (tag[p + 4].u() shl 8) or tag[p + 5].u()
                3 -> int32(tag, p + 4)
                else -> syncsafe(tag, p + 4)
            }
            val body = p + headLen
            if (size < 0 || body + size > end) break
            if (id[0] == 'T' && size > 1) {
                val key = if (version == 2) v22[id] ?: id else id
                text(tag, body, size)?.let { out.putIfAbsent(key, it) }
            }
            p = body + size
        }
        return out
    }

    private val v22 = mapOf("TT2" to "TIT2", "TP1" to "TPE1", "TAL" to "TALB")

    /** The first value of a text frame body: one encoding byte, then the text. */
    private fun text(b: ByteArray, off: Int, size: Int): String? {
        val data = b.copyOfRange(off + 1, off + size)
        val s = when (b[off].toInt()) {
            0 -> String(data, Charsets.ISO_8859_1)
            1 -> String(data, Charsets.UTF_16) // with a byte order mark
            2 -> String(data, Charsets.UTF_16BE)
            else -> String(data, Charsets.UTF_8)
        }
        return s.substringBefore('\u0000').trim().takeIf { it.isNotEmpty() }
    }

    private fun Byte.u() = toInt() and 0xFF

    private fun syncsafe(b: ByteArray, off: Int): Int =
        (b[off].u() and 0x7F shl 21) or (b[off + 1].u() and 0x7F shl 14) or (b[off + 2].u() and 0x7F shl 7) or (b[off + 3].u() and 0x7F)

    private fun int32(b: ByteArray, off: Int): Int =
        (b[off].u() shl 24) or (b[off + 1].u() shl 16) or (b[off + 2].u() shl 8) or b[off + 3].u()
}
