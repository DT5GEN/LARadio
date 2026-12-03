package app.smradio.ui.nav

import app.smradio.ui.nav.Destination.Car
import app.smradio.ui.nav.Destination.CarRecordings
import app.smradio.ui.nav.Destination.CountryRules
import app.smradio.ui.nav.Destination.Genre
import app.smradio.ui.nav.Destination.Proxy
import app.smradio.ui.nav.Destination.Recordings
import app.smradio.ui.nav.Destination.Schedule
import app.smradio.ui.nav.Destination.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screen navigation: replaces the ten show… flags of the old AppRoot. */
class BackStackTest {
    @Test fun `the app starts on the home screen`() {
        val s = BackStack()
        assertNull(s.top)
        assertFalse(s.canGoBack)
    }

    @Test fun `opening screens stacks them and back returns in reverse order`() {
        val s = BackStack().open(Settings).open(Proxy).open(CountryRules)
        assertEquals(CountryRules, s.top)
        assertEquals(Proxy, s.back().top)
        assertEquals(Settings, s.back().back().top)
        assertNull(s.back().back().back().top)
    }

    @Test fun `opening the screen that is already on top does nothing`() =
        assertEquals(listOf(Settings), BackStack().open(Settings).open(Settings).entries)

    @Test fun `back on the home screen stays home`() =
        assertNull(BackStack().back().top)

    // landscape side buttons work from any screen, the old flags hid such a tap behind a higher-priority flag
    @Test fun `a screen opened from another one goes on top`() =
        assertEquals(Settings, BackStack().open(Recordings).open(Settings).top)

    @Test fun `changing the country tab leaves the genre`() {
        val s = BackStack().open(Genre("hiphop")).open(Settings).withoutGenres()
        assertEquals(listOf(Settings), s.entries)
    }

    @Test fun `the genre shown is the last one opened`() =
        assertEquals("rock", BackStack().open(Genre("hiphop")).back().open(Genre("rock")).genre)

    @Test fun `car mode is a shell of its own`() {
        val s = BackStack().open(Car).open(CarRecordings)
        assertTrue(s.inCar)
        assertEquals(CarRecordings, s.top)
        assertFalse(s.back().back().inCar)
    }

    @Test fun `the stack survives being saved as text`() {
        val s = BackStack().open(Genre("hip hop")).open(Recordings).open(Schedule)
        assertEquals(s, BackStack.decode(s.encode()))
    }

    @Test fun `unknown saved entries are dropped`() =
        assertEquals(listOf(Settings), BackStack.decode("settings\nfrom-a-newer-version").entries)

    @Test fun `an empty saved stack is the home screen`() =
        assertNull(BackStack.decode("").top)

    @Test fun `the lyrics screen survives process death too`() {
        val s = BackStack().open(Destination.Lyrics)
        assertEquals(s, BackStack.decode(s.encode()))
    }

    @Test fun `a lyrics page replaces the one already open, so an old text never comes back over the new one`() {
        // log 03.12: a saved song's text was open; "TXT" on the radio opened the radio song, closing it showed the old text
        val s = BackStack().open(Recordings).open(Destination.SavedLyrics).open(Destination.LyricsReader).open(Destination.Lyrics)
        assertEquals(listOf(Recordings, Destination.SavedLyrics, Destination.Lyrics), s.entries)
        val r = BackStack().open(Destination.Lyrics).open(Destination.SavedLyrics).open(Destination.LyricsReader)
        assertEquals(listOf(Destination.SavedLyrics, Destination.LyricsReader), r.entries)
    }
}
