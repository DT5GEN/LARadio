package app.smradio.ui

import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import org.junit.Assert.assertEquals
import org.junit.Test

/** How the address line gives way when it is narrow: the country to its flag, then the name of the genre gets smaller. */
class PathFitTest {
    private val titles = listOf(100, 84, 76, 68)
    private fun fit(width: Int, crumbs: List<Int> = listOf(110), short: Int? = 50, end: Int = 0) = PathFit.fit(width, start = 48, crumbs, short, titles, end)

    @Test fun `there is room for all`() = assertEquals(PathFit.Fit(short = false, size = 0, hidden = 0, titleRoom = 142), fit(300))
    @Test fun `the country becomes its flag first`() = assertEquals(PathFit.Fit(short = true, size = 0, hidden = 0, titleRoom = 142), fit(240))
    @Test fun `then the genre gets smaller`() = assertEquals(PathFit.Fit(short = true, size = 2, hidden = 0, titleRoom = 80), fit(178))
    @Test fun `and at last it is cut`() = assertEquals(PathFit.Fit(short = true, size = 3, hidden = 0, titleRoom = 32), fit(130))

    @Test fun `the mark of the list of genres never goes`() {
        fun fit(width: Int) = PathFit.fit(width, start = 48, listOf(110), 50, titles, end = 0, tail = 40)
        assertEquals("room enough", PathFit.Fit(short = false, size = 0, hidden = 0, titleRoom = 142), fit(300))
        assertEquals("the country goes first", PathFit.Fit(short = true, size = 0, hidden = 0, titleRoom = 142), fit(240))
        assertEquals("the name is cut, the mark is there", PathFit.Fit(short = true, size = 3, hidden = 0, titleRoom = 42), fit(140))
        assertEquals("the flag goes before it", PathFit.Fit(short = true, size = 3, hidden = 1, titleRoom = 62), fit(110))
    }

    @Test fun `what stands at the right goes under the line before the way is shortened`() =
        assertEquals(PathFit.Fit(short = false, size = 0, hidden = 0, titleRoom = 122, endBelow = true), fit(300, listOf(70, 60), short = null, end = 100))

    @Test fun `the farthest screens go first`() =
        assertEquals(PathFit.Fit(short = false, size = 3, hidden = 1, titleRoom = 72), fit(180, listOf(80, 60), short = null))

    @Test fun `the way to a screen has only the screens it belongs to`() {
        fun way(vararg d: Destination) = BackStack(d.toList()).way
        val rock = Destination.Genre("rock")
        assertEquals(listOf(Destination.Settings), way(rock, Destination.Settings, Destination.Countries))
        assertEquals(emptyList<Destination>(), way(Destination.Countries))
        assertEquals("the settings are not in the recordings", emptyList<Destination>(), way(Destination.Recordings, Destination.Settings))
        assertEquals(listOf(Destination.Settings, Destination.Proxy), way(Destination.Settings, Destination.Proxy, Destination.CountryRules))
        assertEquals(listOf(Destination.Recordings), way(Destination.Settings, Destination.Recordings, Destination.Schedule))
        assertEquals("opened from the lyrics", emptyList<Destination>(), way(Destination.Lyrics, Destination.AiServices))
        assertEquals(emptyList<Destination>(), way())
    }

    @Test fun `a part of the way leads to its screen, the radio home`() {
        val s = BackStack(listOf(Destination.Genre("rock"), Destination.Settings, Destination.Countries))
        assertEquals(BackStack(s.entries.take(2)), s.goTo(Destination.Settings))
        assertEquals(s, s.goTo(Destination.Eq))
        assertEquals(BackStack(), s.home())
    }
}
