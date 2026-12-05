package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each phone maker draws the media player its own way; the cover leaves free the places where its controls are. */
class ArtworkLayoutTest {
    @Test fun `Samsung gets the layout measured on One UI`() {
        assertEquals(ArtworkLayout.SAMSUNG, ArtworkLayout.of("samsung"))
        assertEquals(ArtworkLayout.SAMSUNG, ArtworkLayout.of("Samsung"))
    }

    @Test fun `Pixel and everyone else get the stock Android layout`() {
        assertEquals(ArtworkLayout.STOCK, ArtworkLayout.of("Google"))
        assertEquals(ArtworkLayout.STOCK, ArtworkLayout.of("Xiaomi"))
        assertEquals(ArtworkLayout.STOCK, ArtworkLayout.of(null))
    }

    @Test fun `on stock Android the bars and digits sit in the top band, clear of the big play button on the right`() {
        val l = ArtworkLayout.STOCK
        // the play button covers the right quarter from the middle down (art y > 225, x > 390)
        assertTrue(l.digitsBase <= 225f)
        assertTrue(l.barsBottom <= 225f)
        assertTrue(l.digitsRight <= 420f)
    }

    @Test fun `on Samsung the bottom is left to the buttons`() {
        val l = ArtworkLayout.SAMSUNG
        assertTrue(l.digitsBase <= 275f && l.barsBottom <= 275f && l.buttonFrame)
    }
}
