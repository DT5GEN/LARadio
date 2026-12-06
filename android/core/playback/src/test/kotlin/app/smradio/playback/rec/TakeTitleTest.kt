package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Test

class TakeTitleTest {
    @Test fun `artist and song are split at the dash`() {
        assertEquals(TakeTitle.Parts("Queen", "Bohemian Rhapsody"), TakeTitle.split("Queen - Bohemian Rhapsody"))
    }

    @Test fun `only the first dash splits`() {
        assertEquals(TakeTitle.Parts("Jay-Z", "Song - Remix"), TakeTitle.split("Jay-Z - Song - Remix"))
    }

    @Test fun `a title without a dash is the song`() {
        assertEquals(TakeTitle.Parts(null, "Morning Show"), TakeTitle.split("Morning Show"))
        assertEquals(TakeTitle.Parts(null, null), TakeTitle.split(null))
    }

    @Test fun `an empty artist is none`() {
        assertEquals(TakeTitle.Parts(null, "Song"), TakeTitle.split(" - Song"))
    }
}
