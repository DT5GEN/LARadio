package app.smradio.playback

import app.smradio.playback.OfflineOffer.Offer
import app.smradio.playback.OfflineOffer.Own
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The offer to play recordings while there is no network (D-229). */
class OfflineOfferTest {
    private val offer = OfflineOffer()
    private var now = 0L

    /** [sec] seconds of the same, one look a second; the last answer */
    private fun go(sec: Int, recording: Boolean = false, wanted: Boolean = true, silent: Boolean = true, online: Boolean = false, has: Boolean = true): Offer {
        repeat(sec) { now += 1_000; offer.tick(now, recording, wanted, silent, online, has) }
        return offer.offer
    }

    @Test fun `half a minute of silence, counted from the silence and not from the loss of the network`() {
        assertEquals("the stock still plays", Offer.NONE, go(300, silent = false))
        assertEquals(Offer.NONE, go(30))
        assertEquals(Offer.RECORDINGS, go(1))
    }

    @Test fun `the network for a moment starts the count again`() {
        go(25)
        go(1, online = true)
        assertEquals(Offer.NONE, go(30))
        assertEquals(Offer.RECORDINGS, go(1))
    }

    @Test fun `a silent station with the network there offers nothing`() = assertEquals(Offer.NONE, go(600, online = true))

    @Test fun `nothing without recordings, nothing when the radio is paused by the listener`() {
        assertEquals(Offer.NONE, go(120, has = false))
        assertEquals(Offer.NONE, go(120, wanted = false))
    }

    @Test fun `the network comes back before a press, the offer goes`() {
        go(60)
        assertEquals(Offer.NONE, go(1, online = true))
    }

    @Test fun `after the press the radio is offered once the network is back, for as long as recordings play`() {
        go(60)
        assertEquals(Offer.NONE, go(20, recording = true, silent = false))
        assertEquals(Offer.RADIO, go(1, recording = true, silent = false, online = true))
        assertEquals("gone again", Offer.NONE, go(1, recording = true, silent = false))
        assertEquals(Offer.RADIO, go(500, recording = true, silent = false, online = true))
        assertEquals("the radio plays", Offer.NONE, go(1, silent = false, online = true))
        assertEquals("recordings of one's own choice", Offer.NONE, go(60, recording = true, silent = false, online = true))
    }

    @Test fun `the station first, then its genres, then the rest, each in a random order`() {
        val list = (0 until 30).map { Own("r$it", if (it < 10) "kroq" else "other", listOf(if (it < 20) "rock" else "jazz")) }
        val ids = OfflineOffer.order(list, "kroq", listOf("rock"), Random(1))
        assertEquals((0 until 10).map { "r$it" }.toSet(), ids.take(10).toSet())
        assertEquals((10 until 20).map { "r$it" }.toSet(), ids.subList(10, 20).toSet())
        assertEquals(30, ids.toSet().size)
        assertTrue(ids != list.map { it.id })
        assertTrue(ids != OfflineOffer.order(list, "kroq", listOf("rock"), Random(2)))
    }
}
