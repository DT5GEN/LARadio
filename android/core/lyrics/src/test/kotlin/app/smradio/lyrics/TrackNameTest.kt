package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Artist and title for a lyrics search, from the "Artist - Title" a station sends. */
class TrackNameTest {
    @Test fun `artist and title`() = assertEquals(Song("Rihanna", "Umbrella"), TrackName.parse("Rihanna - Umbrella"))

    @Test fun `radio versions are searched under the plain title`() {
        assertEquals(Song("Leon Thomas", "Mutt"), TrackName.parse("Leon Thomas - Mutt (Clean)"))
        assertEquals(Song("Drake", "Nokia"), TrackName.parse("Drake - Nokia [Radio Edit]"))
        assertEquals(Song("Queen", "Bohemian Rhapsody"), TrackName.parse("Queen - Bohemian Rhapsody (Remastered 2011)"))
    }

    @Test fun `featured artists are left out`() {
        assertEquals(Song("Post Malone", "Psycho"), TrackName.parse("Post Malone ft. Ty Dolla \$ign - Psycho"))
        assertEquals(Song("Kendrick Lamar", "Luther"), TrackName.parse("Kendrick Lamar - Luther (feat. SZA)"))
        assertEquals(Song("Mustard", "Parking Lot"), TrackName.parse("Mustard featuring Travis Scott - Parking Lot"))
    }

    @Test fun `only the first dash separates the artist`() =
        assertEquals(Song("Daft Punk", "One More Time - Short"), TrackName.parse("Daft Punk - One More Time - Short"))

    @Test fun `a title without an artist cannot be searched`() {
        assertNull(TrackName.parse("REAL 92.3"))
        assertNull(TrackName.parse(""))
        assertNull(TrackName.parse(" - Umbrella"))
    }

    @Test fun `a saved recording gives artist and title separately`() =
        assertEquals(Song("Rihanna", "Umbrella", durationSec = 275), TrackName.of("Rihanna", "Umbrella (Clean)", 275))

    @Test fun `a saved recording without an artist falls back to its title`() =
        assertEquals(Song("Rihanna", "Umbrella"), TrackName.of(null, "Rihanna - Umbrella", null))

    @Test fun `nothing sent, nothing searched`() = assertNull(TrackName.parse(null))

    @Test fun `a dash at the very start is not an artist`() = assertNull(TrackName.parse(" - Umbrella"))

    @Test fun `a title that is only a radio version is not searched`() {
        assertNull(TrackName.parse("Rihanna - (Radio Edit)"))
        assertNull(TrackName.of("Rihanna", "(Clean)", 200))
    }

    @Test fun `a saved recording without an artist keeps its length`() =
        assertEquals(Song("Rihanna", "Umbrella", 275), TrackName.of(" ", "Rihanna - Umbrella", 275))
}
