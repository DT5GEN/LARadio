package app.smradio.playback.rec

import app.smradio.playback.rec.HlsBytes.AUDIO_PID
import app.smradio.playback.rec.HlsBytes.ID3_PID
import app.smradio.playback.rec.HlsBytes.adts
import app.smradio.playback.rec.HlsBytes.pat
import app.smradio.playback.rec.HlsBytes.pesPackets
import app.smradio.playback.rec.HlsBytes.pmt
import app.smradio.playback.rec.HlsBytes.privFrame
import app.smradio.playback.rec.HlsBytes.tag
import app.smradio.playback.rec.HlsBytes.textFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** One HLS segment in, the station's audio and the ID3 titles out (docs/PROGRESS.md D-149). */
class HlsSegmentDemuxTest {
    private class Out {
        val audio = ByteArrayOutputStream()
        val tags = mutableListOf<Map<String, String>>()
    }

    /** Feeds [bytes] in pieces of [piece] bytes, as the network delivers them. */
    private fun run(bytes: ByteArray, piece: Int = bytes.size): Pair<HlsSegmentDemux, Out> {
        val d = HlsSegmentDemux()
        val o = Out()
        var i = 0
        while (i < bytes.size) {
            val n = minOf(piece, bytes.size - i)
            d.feed(bytes, i, n, { b, off, len -> o.audio.write(b, off, len) }) { o.tags += it }
            i += n
        }
        d.finish { o.tags += it }
        return d to o
    }

    private val song = tag(privFrame(), textFrame("TIT2", "Flowers"), textFrame("TPE1", "Miley Cyrus"))
    private val frames = adts(300) + adts(310, 0x22) + adts(290, 0x33)

    // ---- packed audio (iHeart): an ID3 tag, then plain ADTS frames

    @Test fun `packed aac gives the frames without the tag`() {
        val (d, o) = run(song + frames)
        assertEquals(HlsSegmentDemux.Format.AAC, d.format)
        assertArrayEquals(frames, o.audio.toByteArray())
    }

    @Test fun `the title and artist of the leading tag are reported`() {
        val (_, o) = run(song + frames)
        assertEquals("Flowers", o.tags.single()["TIT2"])
        assertEquals("Miley Cyrus", o.tags.single()["TPE1"])
    }

    @Test fun `byte by byte delivery gives the same result`() {
        val (d, o) = run(song + frames, piece = 1)
        assertEquals(HlsSegmentDemux.Format.AAC, d.format)
        assertArrayEquals(frames, o.audio.toByteArray())
        assertEquals("Flowers", o.tags.single()["TIT2"])
    }

    @Test fun `two tags in a row are both read`() {
        val (_, o) = run(tag(privFrame(), textFrame("TIT2", "First")) + tag(textFrame("TIT2", "Second"), version = 4) + frames)
        assertEquals(listOf("First", "Second"), o.tags.map { it["TIT2"] })
        assertEquals("Second", o.tags[1]["TIT2"])
    }

    @Test fun `a segment without a tag is plain audio`() {
        val (d, o) = run(frames)
        assertEquals(HlsSegmentDemux.Format.AAC, d.format)
        assertArrayEquals(frames, o.audio.toByteArray())
        assertTrue(o.tags.isEmpty())
    }

    @Test fun `packed mp3 is recognised`() {
        val mp3 = HlsBytes.mp3Frame() + HlsBytes.mp3Frame()
        val (d, o) = run(tag(privFrame()) + mp3)
        assertEquals(HlsSegmentDemux.Format.MP3, d.format)
        assertArrayEquals(mp3, o.audio.toByteArray())
    }

    @Test fun `fragmented mp4 and other containers are not recorded`() {
        val mp4 = byteArrayOf(0, 0, 0, 0x18) + "ftypiso6".toByteArray() + ByteArray(200)
        val (d, o) = run(mp4)
        assertNull(d.format)
        assertEquals(0, o.audio.size())
    }

    // ---- MPEG-TS: audio and ID3 metadata in their own streams

    private fun ts(audioType: Int = 0x0F, audio: ByteArray = frames, id3: ByteArray? = song): ByteArray =
        pat() + pmt(audioType, id3 = id3 != null) + (id3?.let { pesPackets(ID3_PID, it, streamId = 0xBD) } ?: ByteArray(0)) +
            pesPackets(AUDIO_PID, audio)

    @Test fun `aac inside mpeg-ts comes out as plain adts`() {
        val (d, o) = run(ts())
        assertEquals(HlsSegmentDemux.Format.AAC, d.format)
        assertArrayEquals(frames, o.audio.toByteArray())
    }

    @Test fun `the id3 stream of mpeg-ts gives the title`() {
        val (_, o) = run(ts())
        assertEquals("Flowers", o.tags.single()["TIT2"])
    }

    @Test fun `mpeg-ts in odd pieces gives the same audio`() {
        val (_, o) = run(ts(), piece = 77)
        assertArrayEquals(frames, o.audio.toByteArray())
        assertEquals("Miley Cyrus", o.tags.single()["TPE1"])
    }

    @Test fun `mp3 inside mpeg-ts is recognised`() {
        val mp3 = HlsBytes.mp3Frame()
        val (d, o) = run(ts(audioType = 0x03, audio = mp3, id3 = null))
        assertEquals(HlsSegmentDemux.Format.MP3, d.format)
        assertArrayEquals(mp3, o.audio.toByteArray())
    }

    @Test fun `audio before the program table is skipped`() {
        val early = pesPackets(AUDIO_PID, adts(100))
        val (_, o) = run(early + ts(id3 = null))
        assertArrayEquals(frames, o.audio.toByteArray())
    }
}
