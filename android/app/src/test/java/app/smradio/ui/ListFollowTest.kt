package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The recordings list follows the song that plays: second from the top, the previous one visible above it (D-126). */
class ListFollowTest {
    @Test fun `the playing song is second from the top`() = assertEquals(19, ListFollow.firstVisible(20))

    @Test fun `the first song stays at the top`() = assertEquals(0, ListFollow.firstVisible(0))

    @Test fun `a song not in the shown list does not move it`() = assertEquals(null, ListFollow.firstVisibleOrNull(-1))

    @Test fun `a far jump scrolls at once, a near one slides`() {
        assertEquals(true, ListFollow.jumps(from = 0, to = 60))
        assertEquals(false, ListFollow.jumps(from = 20, to = 22))
    }
}
