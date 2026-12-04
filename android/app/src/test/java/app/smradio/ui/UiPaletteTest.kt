package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The colour of the whole interface (D-126, hidden menu): green, amber, blue, red. Every palette must stay readable
 * and keep its accents apart from the main colour — otherwise everything melts into one colour.
 */
class UiPaletteTest {
    @Test fun `unknown or missing name falls back to the classic green`() {
        assertEquals(UiPalette.GREEN, UiPalette.of(null))
        assertEquals(UiPalette.GREEN, UiPalette.of("PURPLE"))
        assertEquals(UiPalette.AMBER, UiPalette.of("AMBER"))
    }

    @Test fun `text is easy to read on the background in every palette`() {
        for (p in UiPalette.entries) {
            assertTrue("${p.name} text", UiPalette.contrast(p.text, p.bg) >= 7.0)
            assertTrue("${p.name} muted", UiPalette.contrast(p.muted, p.panel) >= 4.5)
            assertTrue("${p.name} lit", UiPalette.contrast(p.lit, p.panel2) >= 4.5)
        }
    }

    @Test fun `the bars keep three different colours and the record mark stands out`() {
        for (p in UiPalette.entries) {
            assertTrue("${p.name} sand/lit", UiPalette.differ(p.sand, p.lit))
            assertTrue("${p.name} hot/sand", UiPalette.differ(p.hot, p.sand))
            assertTrue("${p.name} error/lit", UiPalette.differ(p.error, p.lit))
        }
    }

    @Test fun `the classic green is exactly the colours the app had`() {
        val g = UiPalette.GREEN
        assertEquals(0xFF39FF6A, g.lit)
        assertEquals(0xFFFFB000, g.sand)
        assertEquals(0xFF020904, g.bg)
    }
}
