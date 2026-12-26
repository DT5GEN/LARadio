package app.smradio.ui

import app.smradio.ui.HeaderFit.Cut
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the top line of a screen goes: beside the camera, or under it when something would lie beneath it. */
class HeaderFitTest {
    // the phone of the user in dp: 384 wide, the camera in the middle, 27 deep
    private val camera = Cut(183, 0, 201, 27)
    private val titles = listOf(120, 100, 90, 80)

    private fun place(cuts: List<Cut> = listOf(camera), inset: Int = 27, statusBar: Int = 0, start: Int = 75, titles: List<Int> = this.titles, end: Int = 0) =
        HeaderFit.place(width = 384, statusBar = statusBar, inset = inset, cuts = cuts, gap = 4, start = start, titles = titles, end = end)

    @Test fun `the name at the left has the room up to the camera or the clock`() {
        fun at(clock: Int, cuts: List<HeaderFit.Cut>) = NameRoom.of(margin = 16, gap = 4, clock = clock, cuts = cuts, height = 28)
        assertEquals(NameRoom(16, 163), at(230, listOf(HeaderFit.Cut(183, 0, 201, 27))))
        assertEquals("the clock is the edge", NameRoom(16, 100), at(120, emptyList()))
        assertEquals("right of a camera in the corner", NameRoom(44, 182), at(230, listOf(HeaderFit.Cut(14, 0, 40, 27))))
        assertEquals("a camera lower than the line", NameRoom(16, 210), at(230, listOf(HeaderFit.Cut(60, 30, 80, 50))))
        assertEquals("no room at all", 0, at(18, emptyList()).width)
    }

    @Test fun `the name is as big as fits, then short, then none`() {
        // widths of the longest of the two lines at the size of one pixel
        fun fit(room: Int) = NameFit.of(room, whole = 12f, short = 8f, least = 9f, most = 14f)
        assertEquals(NameFit(short = false, size = 13f), fit(156))
        assertEquals("not higher than the digits", NameFit(short = false, size = 14f), fit(300))
        assertEquals("the least whole one", NameFit(short = false, size = 9f), fit(108))
        assertEquals(NameFit(short = true, size = 12.5f), fit(100))
        assertEquals(null, fit(71))
    }

    @Test fun `dots of 3 and 4 pixels keep a sign even on both sides`() {
        fun sizes(n: Int, rows: Int, high: Int) = DotGrid.edges(n, rows, high).toList().zipWithNext { a, b -> b - a }
        assertEquals(listOf(4, 3, 4, 3, 4, 3, 4, 3, 4), sizes(9, 9, 32))
        for (high in 24..48) for (n in 1..19) {
            val s = sizes(n, 9, high)
            assertEquals("$n dots, $high", s.reversed(), s)
            assertEquals("no dot differs by more than a pixel or two: $s", true, s.max() - s.min() <= 2)
        }
    }

    @Test fun `a short title stands beside the camera, in the biggest size that fits`() {
        assertEquals(HeaderFit.Place(top = 0, size = 1, titleRoom = 104), place())
        assertEquals(2, place(start = 85).size)
        assertEquals(3, place(start = 95).size)
    }

    @Test fun `a title that fits in no size goes under the camera and is big again`() {
        assertEquals(HeaderFit.Place(top = 27, size = 0, titleRoom = 284), place(start = 100))
    }

    @Test fun `the right part must fit beside the camera too`() {
        assertEquals(0, place(end = 179).top)
        assertEquals(27, place(end = 180).top)
    }

    @Test fun `a camera on the left or two cuts put the line under them`() {
        assertEquals(27, place(cuts = listOf(Cut(20, 0, 50, 27))).top)
        assertEquals(27, place(cuts = listOf(camera, Cut(300, 0, 320, 20))).top)
    }

    @Test fun `without a camera the line starts at the top with the biggest title`() {
        assertEquals(HeaderFit.Place(top = 0, size = 0, titleRoom = 309), place(cuts = emptyList(), inset = 0))
    }

    @Test fun `an unknown shape of the camera - its whole band stays free`() {
        assertEquals(27, place(cuts = emptyList()).top)
    }

    @Test fun `a visible status bar stays free and hides the camera in it`() {
        assertEquals(30, place(statusBar = 30).top)
    }

    @Test fun `a title longer than the screen takes the smallest size and is cut`() {
        assertEquals(HeaderFit.Place(top = 27, size = 3, titleRoom = 309), place(titles = listOf(900, 800, 700, 600)))
    }

    @Test fun `the right part goes under the title when both do not fit in any size`() {
        assertEquals(HeaderFit.Place(top = 27, size = 0, titleRoom = 309, endBelow = true), place(titles = listOf(300, 280, 260, 250), end = 60))
        assertEquals(false, place(titles = listOf(300, 280, 260, 245), end = 60).endBelow)
    }

    // the clock on the same phone: from 251 to the right edge, 21 deep
    private val clock = Cut(251, 0, 384, 21)
    private fun withClock(clock: Cut? = this.clock, cuts: List<Cut> = listOf(camera), inset: Int = 27, width: Int = 384, start: Int = 75, titles: List<Int> = this.titles, end: Int = 0) =
        HeaderFit.place(width = width, statusBar = 0, inset = inset, cuts = cuts, gap = 4, start = start, titles = titles, end = end, clock = clock)

    @Test fun `a title beside the camera does not mind the clock on the other side`() {
        assertEquals(place(), withClock())
    }

    @Test fun `a title that does not fit goes under the camera and the clock and has the whole line`() {
        assertEquals(HeaderFit.Place(top = 27, size = 0, titleRoom = 309), withClock(titles = listOf(300, 280, 260, 250)))
        assertEquals("the clock is deeper", 34, withClock(clock = Cut(200, 0, 384, 34), titles = listOf(300, 280, 260, 250)).top)
    }

    @Test fun `without a camera the title ends before the clock, smaller if it must, or goes under it`() {
        fun at(vararg t: Int) = withClock(cuts = emptyList(), inset = 0, titles = t.toList())
        assertEquals(HeaderFit.Place(top = 0, size = 0, titleRoom = 172), at(172, 150, 140, 130))
        assertEquals(HeaderFit.Place(top = 0, size = 2, titleRoom = 172), at(200, 180, 170, 160))
        assertEquals(HeaderFit.Place(top = 21, size = 0, titleRoom = 309), at(250, 230, 210, 200))
    }

    @Test fun `a button at the right stands under the clock, the title may still be beside the camera`() {
        assertEquals(HeaderFit.Place(top = 21, size = 1, titleRoom = 104), withClock(end = 60))
        assertEquals(21, withClock(cuts = emptyList(), inset = 0, end = 60).top)
        assertEquals("too wide for the right of the camera", 27, withClock(end = 200).top)
    }

    @Test fun `a camera in the right corner - the title ends before the clock`() {
        val corner = Cut(340, 0, 370, 27)
        val clock = Cut(200, 0, 336, 21)
        assertEquals(HeaderFit.Place(top = 0, size = 1, titleRoom = 121), withClock(clock = clock, cuts = listOf(corner), titles = listOf(130, 110, 100, 90)))
        assertEquals("under the clock, before the camera", HeaderFit.Place(top = 21, size = 1, titleRoom = 261), withClock(clock = clock, cuts = listOf(corner), titles = listOf(160, 150, 140, 130)))
    }

    @Test fun `the clock steps aside from a camera in its corner, and gives up its signs one by one when there is no room`() {
        fun spot(cuts: List<Cut>, width: Int = 384, looks: List<Int> = listOf(153, 120, 95)) = ClockSpot.place(width = width, margin = 16, gap = 4, cuts = cuts, height = 21, looks = looks)
        assertEquals(ClockSpot(left = 215, look = 0), spot(emptyList()))
        assertEquals(ClockSpot(left = 215, look = 0), spot(listOf(camera)))
        assertEquals(ClockSpot(left = 193, look = 0), spot(listOf(Cut(350, 0, 370, 27))))
        assertEquals("a hole at the left is not in the way", ClockSpot(left = 215, look = 0), spot(listOf(Cut(20, 0, 50, 27))))
        val middle = listOf(Cut(151, 0, 169, 27))
        assertEquals("without the percent", ClockSpot(left = 184, look = 1), spot(middle, width = 320))
        assertEquals("and without the satellite", ClockSpot(left = 194, look = 2), spot(middle, width = 320, looks = listOf(170, 140, 110)))
        assertEquals("the least stays whatever happens", ClockSpot(left = 154, look = 2), spot(middle, width = 320, looks = listOf(190, 170, 150)))
    }
}
