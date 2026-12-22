package app.smradio.playback.rec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * An ICY stream is audio with a metadata block every `metaint` bytes: one length byte (×16), then the text.
 * The demuxer splits it whatever the read sizes are (moved out of TrackRecorder, D-133).
 */
class IcyDemuxTest {
    private fun meta(text: String): ByteArray {
        val body = text.toByteArray()
        val blocks = (body.size + 15) / 16
        return byteArrayOf(blocks.toByte()) + body + ByteArray(blocks * 16 - body.size)
    }

    // 4 audio bytes, metadata, 4 audio bytes, an empty metadata block (length 0), 2 audio bytes
    private val stream = byteArrayOf(1, 2, 3, 4) + meta("StreamTitle='A - B';") + byteArrayOf(5, 6, 7, 8) + byteArrayOf(0) + byteArrayOf(9, 10)

    private fun run(chunk: Int): Pair<ByteArray, List<String>> {
        val d = IcyDemux(metaint = 4)
        val audio = ByteArrayOutputStream()
        val metas = mutableListOf<String>()
        var i = 0
        while (i < stream.size) {
            val n = minOf(chunk, stream.size - i)
            d.feed(stream, i, n, { b, o, len -> audio.write(b, o, len) }) { raw -> metas += String(raw).trimEnd('\u0000'); true }
            i += n
        }
        return audio.toByteArray() to metas
    }

    @Test fun `audio and metadata come apart in one read`() {
        val (audio, metas) = run(chunk = 1000)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), audio)
        assertEquals(listOf("StreamTitle='A - B';"), metas)
    }

    @Test fun `and the same in reads of one byte`() {
        val (audio, metas) = run(chunk = 1)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), audio)
        assertEquals(listOf("StreamTitle='A - B';"), metas)
    }

    @Test fun `a failure while the audio is taken does not lose the place in the stream`() {
        val d = IcyDemux(metaint = 4)
        val metas = mutableListOf<String>()
        val keep = { raw: ByteArray -> metas += String(raw).trimEnd('\u0000'); true }
        // the stream ends two bytes into the next piece of audio: two more and an empty block, then it repeats
        try { d.feed(stream, 0, stream.size, { _, _, _ -> error("disk full") }, keep) } catch (_: IllegalStateException) { }
        val audio = ByteArrayOutputStream()
        val next = byteArrayOf(11, 12, 0) + stream
        d.feed(next, 0, next.size, { b, o, n -> audio.write(b, o, n) }, keep)
        assertArrayEquals(byteArrayOf(11, 12, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10), audio.toByteArray())
        assertEquals(listOf("StreamTitle='A - B';", "StreamTitle='A - B';"), metas)
    }

    @Test fun `a block that is not text says the place in the stream is lost`() {
        assertEquals(true, IcyMetadata.isText("StreamTitle='A - B';".toByteArray() + ByteArray(12)))
        assertEquals(true, IcyMetadata.isText("StreamTitle='Нічна';".toByteArray()))
        assertEquals(true, IcyMetadata.isText(ByteArray(16)))
        assertEquals(false, IcyMetadata.isText(ByteArray(160) { (it * 37).toByte() }))
    }

    @Test fun `without metaint everything is audio`() {
        val d = IcyDemux(metaint = 0)
        val audio = ByteArrayOutputStream()
        d.feed(stream, 0, stream.size, { b, o, n -> audio.write(b, o, n) }) { true }
        assertEquals(stream.size, audio.size())
    }

    @Test fun `a metadata block can stop the reading right after it`() {
        val d = IcyDemux(metaint = 4)
        val audio = ByteArrayOutputStream()
        val stopped = !d.feed(stream, 0, stream.size, { b, o, n -> audio.write(b, o, n) }) { false }
        assertEquals(true, stopped)
        // the audio after the block (the next song) is not written
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), audio.toByteArray())
    }

    @Test fun `a new connection counts from its own start, half a block of the old one is dropped`() {
        val d = IcyDemux(metaint = 4)
        val audio = ByteArrayOutputStream()
        val metas = mutableListOf<String>()
        // the old connection broke inside its metadata block
        d.feed(stream, 0, 7, { b, o, n -> audio.write(b, o, n) }) { metas += "old"; true }
        d.reset(metaint = 4)
        audio.reset()
        d.feed(stream, 0, stream.size, { b, o, n -> audio.write(b, o, n) }) { raw -> metas += String(raw).trimEnd('\u0000'); true }
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), audio.toByteArray())
        assertEquals(listOf("StreamTitle='A - B';"), metas)
    }
}
