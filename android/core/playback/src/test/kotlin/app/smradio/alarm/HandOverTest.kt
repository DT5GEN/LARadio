package app.smradio.alarm

import app.smradio.alarm.HandOver.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "Listen on" while the station may not answer. */
class HandOverTest {
    /** what is told each tenth of a second from [from] to [to], without the waiting */
    private fun HandOver.run(from: Long, to: Long, plays: (Long) -> Boolean = { false }): List<Pair<Long, Step>> {
        val said = mutableListOf<Pair<Long, Step>>()
        for (now in from..to step 100) {
            val s = tick(now, plays(now))
            if (s != Step.WAIT) said += now to s
            if (s == Step.DONE || s == Step.GIVE_UP) break
        }
        return said
    }

    @Test fun `the station sounds and the ring leaves`() =
        assertEquals(listOf(3_000L to Step.DONE), HandOver(0, station = true, recordings = true).run(0, 60_000) { it >= 3_000 })

    @Test fun `a silent station gives its place to the recordings, once`() =
        assertEquals(listOf(15_000L to Step.RECORDINGS, 16_000L to Step.DONE), HandOver(0, station = true, recordings = true).run(0, 60_000) { it >= 16_000 })

    @Test fun `without recordings the ring just ends`() =
        assertEquals(listOf(15_000L to Step.GIVE_UP), HandOver(0, station = true, recordings = false).run(0, 60_000))

    @Test fun `recordings that do not sound do not hold the ring for ever`() =
        assertEquals(listOf(15_000L to Step.RECORDINGS, 30_000L to Step.GIVE_UP), HandOver(0, station = true, recordings = true).run(0, 60_000))

    @Test fun `with no station the recordings begin at once`() =
        assertEquals(listOf(500L to Step.RECORDINGS, 900L to Step.DONE), HandOver(500, station = false, recordings = true).run(500, 60_000) { it >= 900 })

    @Test fun `the tune is low from the press on`() {
        val h = HandOver(0, station = true, recordings = true)
        assertEquals(0.2f, h.tune(1f)!!, 0f)
        assertEquals("already lower", 0.1f, h.tune(0.1f)!!, 0f)
        assertNull("it had left already", h.tune(null))
    }
}
