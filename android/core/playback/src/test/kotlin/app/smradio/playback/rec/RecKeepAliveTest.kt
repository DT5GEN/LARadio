package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Test

/** A song finishing in the background needs a foreground service, or Android may kill the process mid-song. */
class RecKeepAliveTest {
    @Test fun `a background song starts the service`() =
        assertEquals(RecKeepAlive.Action.START, RecKeepAlive.next(background = "Tyga - Rack City", running = false, shown = null))

    @Test fun `another song in the background updates the notification`() =
        assertEquals(RecKeepAlive.Action.UPDATE, RecKeepAlive.next("Leon Thomas - Mutt", running = true, shown = "Tyga - Rack City"))

    @Test fun `the same song changes nothing`() =
        assertEquals(RecKeepAlive.Action.NONE, RecKeepAlive.next("Tyga - Rack City", running = true, shown = "Tyga - Rack City"))

    @Test fun `when the song is saved the service stops`() =
        assertEquals(RecKeepAlive.Action.STOP, RecKeepAlive.next(background = null, running = true, shown = "Tyga - Rack City"))

    @Test fun `nothing in the background and no service — nothing to do`() =
        assertEquals(RecKeepAlive.Action.NONE, RecKeepAlive.next(background = null, running = false, shown = null))
}
