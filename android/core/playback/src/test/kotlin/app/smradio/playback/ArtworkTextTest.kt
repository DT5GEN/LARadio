package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the player's cover shows in segment digits: the frequency and its band, or "LIVE" for an internet station. */
class ArtworkTextTest {
    @Test fun `a recording says so beside the frequency of its station, or alone`() {
        assertEquals(ArtworkText("92.3", "ЗАПИСЬ", "ЗАПИСЬ"), ArtworkText.ofRecording("92.3 FM", "ЗАПИСЬ"))
        assertEquals(ArtworkText(null, "", "ЗАПИСЬ"), ArtworkText.ofRecording("WEB", "ЗАПИСЬ"))
        assertEquals(ArtworkText(null, "", "ЗАПИСЬ"), ArtworkText.ofRecording(null, "ЗАПИСЬ"))
        assertEquals("LIVE", ArtworkText.of(null).word)
    }

    @Test fun `an FM frequency splits into digits and band`() =
        assertEquals(ArtworkText("92.3", "FM"), ArtworkText.of("92.3 FM"))

    @Test fun `an AM frequency keeps its four digits`() =
        assertEquals(ArtworkText("1080", "AM"), ArtworkText.of("1080 AM"))

    @Test fun `digits alone are taken as FM below 200 and AM above`() {
        assertEquals(ArtworkText("105.9", "FM"), ArtworkText.of("105.9"))
        assertEquals(ArtworkText("870", "AM"), ArtworkText.of("870"))
    }

    @Test fun `no frequency or words only — an internet station`() {
        assertEquals(ArtworkText(null, "WEB"), ArtworkText.of(null))
        assertEquals(ArtworkText(null, "WEB"), ArtworkText.of("WEB"))
        assertEquals(ArtworkText(null, "WEB"), ArtworkText.of("  "))
    }

    @Test fun `a comma is read as the decimal point`() =
        assertEquals(ArtworkText("101.7", "FM"), ArtworkText.of("101,7 МГц"))

    @Test fun `the bars of a station are the same every time and differ between stations`() {
        assertEquals(ArtworkText.bars("krrl", 12, 9), ArtworkText.bars("krrl", 12, 9))
        assertTrue(ArtworkText.bars("krrl", 12, 9) != ArtworkText.bars("kpwr", 12, 9))
        assertTrue(ArtworkText.bars("krrl", 12, 9).all { it in 1 until 9 })
    }
}
