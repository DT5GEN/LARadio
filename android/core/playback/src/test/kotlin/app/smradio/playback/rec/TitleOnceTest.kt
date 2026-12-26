package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Test

/** The artist a station sends twice. */
class TitleOnceTest {
    @Test fun `the second name of the artist goes`() {
        assertEquals("KAZKA - Plakala", TakeTitle.once("KAZKA - KAZKA - Plakala"))
        assertEquals("RSAC - NBA", TakeTitle.once("RSAC - rsac  -  NBA"))
        assertEquals("The  Doors – Riders", TakeTitle.once("The  Doors – THE DOORS — Riders"))
        assertEquals("three times", "ABBA - SOS", TakeTitle.once("ABBA - ABBA - ABBA - SOS"))
    }

    @Test fun `only the whole name with a dash after it`() {
        for (t in listOf("Duran Duran - Duran Duran", "Boney M - Boney M. Medley", "Boney M - Boney M. - Medley", "AC - AC-DC", "ABBA - ABBA - ", "A - B - C", "KAZKA", "- text", ""))
            assertEquals(t, TakeTitle.once(t))
    }

    @Test fun `it is one rule for what is shown, saved and looked for`() {
        assertEquals("KAZKA - Plakala", IcyMetadata.liveTrack("KAZKA - KAZKA - Plakala", "Жаңа MIX"))
        assertEquals("KAZKA - Plakala", IcyMetadata.id3Track("KAZKA - Plakala", "KAZKA"))
        assertEquals("KAZKA - Plakala", IcyMetadata.classify("""title="KAZKA - Plakala",artist="KAZKA",url="song_spot="M" """, null).text)
        assertEquals(TakeTitle.Parts("KAZKA", "Plakala"), TakeTitle.split(IcyMetadata.classify("KAZKA - KAZKA - Plakala", null).text))
    }
}
