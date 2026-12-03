package app.smradio.share

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Title and artist written into an .m4a (MP4) as iTunes tags, which Telegram and players show. */
class Mp4TagsTest {
    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
        return ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(type.toByteArray(Charsets.ISO_8859_1)).put(body).array()
    }
    private fun u32(v: Int) = ByteBuffer.allocate(4).putInt(v).array()
    private fun stco(vararg offsets: Int) = box("stco", u32(0), u32(offsets.size), *offsets.map { u32(it) }.toTypedArray())
    private fun moov(vararg offsets: Int) = box("moov", box("mvhd", ByteArray(4)), box("trak", box("mdia", box("minf", box("stbl", stco(*offsets))))))

    /** top-level boxes: type to (offset, size) */
    private fun top(b: ByteArray): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        var p = 0
        while (p + 8 <= b.size) {
            val size = ByteBuffer.wrap(b, p, 4).int
            out += String(b, p + 4, 4, Charsets.ISO_8859_1) to p
            p += size
        }
        return out
    }

    private fun chunkOffsets(b: ByteArray): List<Int> {
        val at = String(b, Charsets.ISO_8859_1).indexOf("stco") - 4
        val n = ByteBuffer.wrap(b, at + 12, 4).int
        return (0 until n).map { ByteBuffer.wrap(b, at + 16 + it * 4, 4).int }
    }

    private val ftyp = box("ftyp", "M4A ".toByteArray(), u32(0))
    private val audio = ByteArray(64) { it.toByte() }

    @Test fun `moov after the audio - tags are added and the audio offsets stay`() {
        val mdat = box("mdat", audio)
        val file = ftyp + mdat + moov(ftyp.size + 8)
        val out = Mp4Tags.write(file, title = "Umbrella", artist = "Rihanna")
        assertEquals(listOf(ftyp.size + 8), chunkOffsets(out))
        // box names start with the byte 0xA9 ("©" in Latin-1), the values are UTF-8
        val names = String(out, Charsets.ISO_8859_1)
        assertTrue(names.contains("©nam") && names.contains("©ART"))
        val text = String(out, Charsets.UTF_8)
        assertTrue(text.contains("Umbrella") && text.contains("Rihanna"))
        // the audio bytes are untouched and still where the offsets point
        assertArrayEquals(audio, out.copyOfRange(ftyp.size + 8, ftyp.size + 8 + audio.size))
    }

    @Test fun `moov before the audio - offsets move by the size of the added tags`() {
        val m = moov(0)
        val mdatAt = ftyp.size + m.size
        val file = ftyp + moov(mdatAt + 8) + box("mdat", audio)
        val out = Mp4Tags.write(file, title = "Umbrella", artist = "Rihanna")
        val newMdat = top(out).first { it.first == "mdat" }.second
        assertEquals(listOf(newMdat + 8), chunkOffsets(out))
        assertArrayEquals(audio, out.copyOfRange(newMdat + 8, newMdat + 8 + audio.size))
    }

    @Test fun `box sizes add up after the change`() {
        val out = Mp4Tags.write(ftyp + box("mdat", audio) + moov(ftyp.size + 8), "T", "A")
        val boxes = top(out)
        assertEquals(listOf("ftyp", "mdat", "moov"), boxes.map { it.first })
        val moovAt = boxes.last().second
        assertEquals(out.size - moovAt, ByteBuffer.wrap(out, moovAt, 4).int)
    }

    @Test fun `no artist writes the title only`() {
        val out = Mp4Tags.write(ftyp + box("mdat", audio) + moov(ftyp.size + 8), "Umbrella", null)
        val names = String(out, Charsets.ISO_8859_1)
        assertTrue(names.contains("©nam") && !names.contains("©ART"))
    }

    @Test fun `cyrillic titles are stored as UTF-8`() {
        val out = Mp4Tags.write(ftyp + box("mdat", audio) + moov(ftyp.size + 8), "Группа крови", "Кино")
        val text = String(out, Charsets.UTF_8)
        assertTrue(text.contains("Группа крови") && text.contains("Кино"))
    }

    @Test fun `a file without moov is returned unchanged`() {
        val file = ftyp + box("mdat", audio)
        assertArrayEquals(file, Mp4Tags.write(file, "T", "A"))
    }
}
