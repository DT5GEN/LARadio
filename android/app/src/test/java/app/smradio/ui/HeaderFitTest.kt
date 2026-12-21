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
}
