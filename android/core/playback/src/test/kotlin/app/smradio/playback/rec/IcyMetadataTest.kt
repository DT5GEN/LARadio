package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IcyMetadataTest {
    private fun block(text: String, charset: java.nio.charset.Charset = Charsets.UTF_8): ByteArray {
        val b = text.toByteArray(charset)
        return b + ByteArray(16 - b.size % 16) // ICY blocks are padded with zeros to 16 bytes
    }

    // ---- StreamTitle extraction

    @Test fun `title is read from a padded metadata block`() =
        assertEquals("Daft Punk - One More Time", IcyMetadata.streamTitle(block("StreamTitle='Daft Punk - One More Time';StreamUrl='';")))

    @Test fun `apostrophes inside the title survive`() =
        assertEquals("Guns N' Roses - Patience", IcyMetadata.streamTitle(block("StreamTitle='Guns N' Roses - Patience';")))

    @Test fun `a block without the closing semicolon is still read`() =
        assertEquals("Song", IcyMetadata.streamTitle(block("StreamTitle='Song'")))

    @Test fun `latin-1 titles are decoded when the bytes are not utf-8`() =
        assertEquals("Björk - Jóga", IcyMetadata.streamTitle(block("StreamTitle='Björk - Jóga';", Charsets.ISO_8859_1)))

    @Test fun `utf-8 cyrillic is kept`() =
        assertEquals("Кино - Группа крови", IcyMetadata.streamTitle(block("StreamTitle='Кино - Группа крови';")))

    @Test fun `empty or missing title gives null`() {
        assertNull(IcyMetadata.streamTitle(block("StreamTitle='';")))
        assertNull(IcyMetadata.streamTitle(block("StreamUrl='x';")))
    }

    // ---- song or not

    @Test fun `plain artist - title is a song`() {
        val t = IcyMetadata.classify("Daft Punk - One More Time", stationName = "KCRW")
        assertEquals("Daft Punk - One More Time", t.text)
        assertTrue(t.music)
    }

    @Test fun `the station name instead of a title means a jingle or an ad`() =
        assertFalse(IcyMetadata.classify("REAL 92.3", stationName = "real 92.3").music)

    @Test fun `triton metadata with song_spot M is a song`() {
        val t = IcyMetadata.classify("text=\"Drake - Hotline Bling\" song_spot=\"M\" MediaBaseId=\"1\"", stationName = null)
        assertEquals("Drake - Hotline Bling", t.text)
        assertTrue(t.music)
    }

    @Test fun `triton metadata with another song_spot is not a song`() {
        val t = IcyMetadata.classify("text=\"1567579-139 Ttwn\" song_spot=\"T\"", stationName = null)
        assertEquals("1567579-139 Ttwn", t.text)
        assertFalse(t.music)
    }

    @Test fun `triton metadata without song_spot counts as a song`() =
        assertTrue(IcyMetadata.classify("text=\"Artist - Title\"", stationName = null).music)

    @Test fun `song_spot is case-insensitive`() =
        assertTrue(IcyMetadata.classify("text=\"A - B\" song_spot=\"m\"", stationName = null).music)

    // ---- real lines from the device log of 2026-11-30 (REAL 92.3, KFI on iHeart)

    @Test fun `iheart keeps the artist that comes before text=`() {
        val t = IcyMetadata.classify("Leon Thomas - text=\"Mutt\" song_spot=\"M\" MediaBaseId=\"3048798\" itunesTrackId=\"0\"", stationName = "Real 92.3")
        assertEquals("Leon Thomas - Mutt", t.text)
        assertTrue(t.music)
    }

    @Test fun `iheart station id with song_spot T is not a song`() =
        assertFalse(IcyMetadata.classify("LA's NEW Home for Hip Hop - text=\"Real 92-3\" song_spot=\"T\" MediaBaseId=\"0\"", stationName = "Real 92.3").music)

    // this format made REC refuse real songs as "jingles"
    @Test fun `iheart title-artist format with song_spot F is a song`() {
        val raw = "title=\"Psycho\",artist=\"POST MALONE / TY DOLLA \$IGN\",url=\"song_spot=\"F\" MediaBaseId=\"0\" itunesTrackId=\"0\"\""
        val t = IcyMetadata.classify(raw, stationName = "Real 92.3")
        assertEquals("POST MALONE / TY DOLLA \$IGN - Psycho", t.text)
        assertTrue(t.music)
    }

    @Test fun `iheart ad break marker is not a song`() =
        assertFalse(IcyMetadata.classify("- text=\"Spot Block End\" amgTrackId=\"9876543\" length=\"00:00:00\"", stationName = "KFI").music)

    @Test fun `metadata without any title is not a song`() =
        assertFalse(IcyMetadata.classify("text=\"\" song_spot=\"M\"", stationName = null).music)

    // ВИА СССР (Radio Browser, Russia) sends a JSON blob in StreamTitle: {"status":1,...}
    @Test fun `a JSON blob instead of a title is not a song and shows nothing`() {
        assertEquals(IcyTitle("", false), IcyMetadata.classify("""{"status":1,"data":{"artist":"x"}}""", "ВИА СССР"))
        assertEquals(IcyTitle("", false), IcyMetadata.classify("""[{"title":"x"}]""", null))
    }

    @Test fun `a web address or a lone dash is not a title`() {
        assertEquals(IcyTitle("", false), IcyMetadata.classify("https://radio.example.com", null))
        assertEquals(IcyTitle("", false), IcyMetadata.classify(" - ", null))
    }

    @Test fun `the track shown under the station is the song, nothing for jingles and junk`() {
        assertEquals("Rihanna - Umbrella", IcyMetadata.liveTrack("Rihanna - Umbrella", "POWER 106"))
        assertEquals("Leon Thomas - Mutt", IcyMetadata.liveTrack("""title="Mutt",artist="Leon Thomas",url="song_spot=\"M\""""", "REAL 92.3"))
        assertEquals(null, IcyMetadata.liveTrack("REAL 92.3", "REAL 92.3"))
        assertEquals(null, IcyMetadata.liveTrack("""{"status":1}""", "ВИА СССР"))
        assertEquals(null, IcyMetadata.liveTrack("   ", null))
    }

    // HLS stations send ID3 frames instead: TIT2 title, TPE1 artist
    @Test fun `id3 title and artist make one line`() {
        assertEquals("Drake - Nokia", IcyMetadata.id3Track(title = "Nokia", artist = "Drake"))
        assertEquals("Nokia", IcyMetadata.id3Track(title = "Nokia", artist = null))
        assertEquals(null, IcyMetadata.id3Track(title = " ", artist = "Drake"))
    }

    @Test fun `a JSON blob, a web address or a lone dash is not a title (D-127)`() {
        assertTrue(IcyMetadata.isJunk("""{"status":1,"message":"Ok","result":"Ok","errorCode":0} 0"""))
        assertTrue(IcyMetadata.isJunk("  [1,2]"))
        assertTrue(IcyMetadata.isJunk("www.station.ru"))
        assertTrue(IcyMetadata.isJunk(" - "))
        assertFalse(IcyMetadata.isJunk("Ice Cube - Check Yo Self"))
    }

    // «Айсын FM» 06.12: the title came as «îòàíûì ñåí» — Windows-1251 read as Latin-1
    @Test fun `windows-1251 cyrillic titles are decoded when the bytes are not utf-8`() =
        assertEquals("Кино - Группа крови", IcyMetadata.streamTitle(block("StreamTitle='Кино - Группа крови';", charset("windows-1251"))))

    @Test fun `a short windows-1251 title is decoded too`() =
        assertEquals("Кино", IcyMetadata.streamTitle(block("StreamTitle='Кино';", charset("windows-1251"))))
}
