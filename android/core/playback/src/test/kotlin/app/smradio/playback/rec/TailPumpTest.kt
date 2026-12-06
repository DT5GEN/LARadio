package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Finishing a song on its own connection: an ICY stream made of MP3 frames and title blocks. */
class TailPumpTest {
    private val metaint = 1_000

    /** MPEG-1 layer III, 128 kbit/s, 44.1 kHz: 417-byte frames */
    private fun audio(bytes: Int) = ByteArray(bytes) { i -> when (i % 417) { 0 -> 0xFF.toByte(); 1 -> 0xFB.toByte(); 2 -> 0x90.toByte(); 3 -> 0x64; else -> 0 } }

    private fun meta(title: String?): ByteArray {
        if (title == null) return byteArrayOf(0)
        val text = "StreamTitle='$title';".toByteArray()
        val blocks = (text.size + 15) / 16
        return byteArrayOf(blocks.toByte()) + text + ByteArray(blocks * 16 - text.size)
    }

    /** blocks of [metaint] audio bytes, each followed by its title (null: no title) */
    private fun stream(vararg titles: String?): ByteArray {
        val out = ByteArrayOutputStream()
        val a = audio(metaint * titles.size)
        titles.forEachIndexed { i, t -> out.write(a, i * metaint, metaint); out.write(meta(t)) }
        return out.toByteArray()
    }

    private val written = ByteArrayOutputStream()
    private fun pump(bytes: ByteArray, song: String? = "A - B", stop: () -> Boolean = { false }, late: () -> Boolean = { false }) =
        TailPump("mp3", RecPress.Kind.SONG, song, "KROQ").pump(ByteArrayInputStream(bytes), metaint, { b, o, n -> written.write(b, o, n) }, stop, late)

    @Test fun `the song still playing goes on until the next title`() {
        val why = pump(stream("A - B", null, "C - D", null))
        assertEquals("новая метка эфира: «C - D»", why)
        assertTrue(written.size() >= 2 * metaint)
        assertEquals(0xFF.toByte(), written.toByteArray()[0])
    }

    @Test fun `a different first title ends it at once`() {
        assertEquals("новая метка эфира: «C - D»", pump(stream("C - D", null)))
    }

    @Test fun `the end of the stream ends it`() {
        assertEquals("поток закончился", pump(stream("A - B", null)))
        assertEquals(2 * metaint, written.size())
    }

    @Test fun `the user can stop it`() {
        assertEquals("остановлено пользователем", pump(stream(null), stop = { true }))
        assertEquals(0, written.size())
    }

    @Test fun `the time limit ends it`() {
        assertEquals("предел длительности", pump(stream(null), late = { true }))
    }

    @Test fun `entities in the station title are decoded before comparing`() {
        val p = TailPump("mp3", RecPress.Kind.SONG, "Tom & Jerry", "KROQ") { it.replace("&amp;", "&") }
        val why = p.pump(ByteArrayInputStream(stream("Tom &amp; Jerry", null)), metaint, { b, o, n -> written.write(b, o, n) }, { false }, { false })
        assertEquals("поток закончился", why)
    }
}
