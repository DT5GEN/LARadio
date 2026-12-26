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

    // "МАШИНА" and "ВЫХОД" change the size only: what is open stays open (user, 25.12)

    private val lyrics = Destination.Lyrics

    @Test fun `the car goes on with the open lyrics, and the way out leads back to them`() {
        val car = BackStack().open(Recordings).open(lyrics).openCar()
        assertTrue(car.carScreen)
        assertTrue(car.carText)
        assertEquals(listOf(Recordings, lyrics), car.leaveCar().entries)
    }

    @Test fun `from the stations and the settings the car opens with the stations`() {
        for (s in listOf(BackStack(), BackStack().open(Genre("rock")), BackStack().open(lyrics).open(Settings))) {
            val car = s.openCar()
            assertEquals(Car, car.top)
            assertFalse("$s", car.carText)
            assertEquals(s, car.leaveCar())
        }
    }

    @Test fun `lyrics opened in the car stay open on the way out`() =
        assertEquals(listOf(Genre("rock"), lyrics), BackStack().open(Genre("rock")).openCar().showCarText(true).leaveCar().entries)

    @Test fun `lyrics closed in the car do not come back on the way out`() {
        val closed = BackStack().open(lyrics).openCar().showCarText(false)
        assertTrue(closed.carScreen)
        assertFalse(closed.carText)
        assertNull(closed.leaveCar().top)
        val again = closed.showCarText(true)
        assertTrue(again.carText)
        assertEquals(listOf(lyrics), again.leaveCar().entries)
    }

    @Test fun `closing in the car takes away the lyrics left far below too`() =
        assertEquals(listOf(Settings), BackStack().open(lyrics).open(Settings).openCar().showCarText(true).showCarText(false).leaveCar().entries)

    @Test fun `the recordings and the forecast of the car keep its lyrics`() {
        for (d in listOf(CarRecordings, Destination.Forecast)) {
            val over = BackStack().open(lyrics).openCar().open(d)
            assertFalse("$d is a screen of its own", over.carScreen)
            assertTrue(over.back().carScreen && over.back().carText)
            assertFalse(BackStack().openCar().open(d).back().carText)
        }
    }

    @Test fun `a text opened to be read goes on in the car only when that song sounds`() {
        val reader = BackStack().open(Destination.SavedLyrics).open(Destination.LyricsReader)
        assertFalse(reader.openCar(readerSounds = false).carText)
        assertEquals("the read text is still open", reader, reader.openCar(readerSounds = false).leaveCar())
        val same = reader.openCar(readerSounds = true)
        assertTrue(same.carText)
        assertEquals(listOf(Destination.SavedLyrics, lyrics), same.leaveCar().entries)
        assertFalse("only the read text counts", BackStack().open(Settings).openCar(readerSounds = true).carText)
    }

    // the second press of a button closes what the first one opened (D-215)

    @Test fun `the second press closes the screen and shows what was there before`() {
        val before = BackStack().open(Genre("rock")).open(Recordings)
        assertEquals(before.open(Destination.Eq), before.toggle(Destination.Eq))
        assertEquals(before, before.toggle(Destination.Eq).toggle(Destination.Eq))
        assertEquals(BackStack(), BackStack().toggle(Settings).toggle(Settings))
    }

    @Test fun `what lies over the screen closes with it`() {
        val s = BackStack().open(Genre("rock")).open(Settings).open(Destination.Countries).open(Destination.Eq)
        assertEquals(listOf(Genre("rock")), s.toggle(Settings).entries)
        assertEquals("only the equalizer", listOf(Genre("rock"), Settings, Destination.Countries), s.toggle(Destination.Eq).entries)
    }

    @Test fun `the button of the lyrics opens and closes their page, a text to be read gives way to it`() {
        val list = BackStack().open(Recordings).open(Destination.SavedLyrics)
        assertEquals(list.open(lyrics), list.open(Destination.LyricsReader).toggle(lyrics))
        assertEquals(list, list.open(lyrics).toggle(lyrics))
    }

    @Test fun `the lyrics of the car survive being saved as text`() {
        val car = BackStack().open(lyrics).openCar()
        assertEquals(car, BackStack.decode(car.encode()))
        assertTrue(BackStack.decode(car.encode()).carText)
    }

    @Test fun `out of the car there is nothing to leave or to show`() {
        val s = BackStack().open(lyrics)
        assertEquals(s, s.leaveCar())
        assertFalse(s.carText || s.carScreen)
    }
}
