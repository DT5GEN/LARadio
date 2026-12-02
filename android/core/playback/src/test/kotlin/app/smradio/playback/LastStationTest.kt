package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What is remembered about the last station so it comes back after the process was killed. */
class LastStationTest {
    private val catalog = setOf("krrl", "kiis", "kpwr", "knx")

    @Test fun `the station comes back inside its list so prev and next still work`() {
        val r = LastStation("kiis", listOf("krrl", "kiis", "kpwr")).restore(catalog)!!
        assertEquals(listOf("krrl", "kiis", "kpwr"), r.ids)
        assertEquals(1, r.index)
    }

    @Test fun `stations that left the catalog are skipped`() {
        val r = LastStation("kpwr", listOf("gone", "krrl", "kpwr")).restore(catalog)!!
        assertEquals(listOf("krrl", "kpwr"), r.ids)
        assertEquals(1, r.index)
    }

    @Test fun `a station that left the catalog is not restored`() =
        assertNull(LastStation("gone", listOf("gone", "krrl")).restore(catalog))

    @Test fun `a station missing from its own list is put in front`() {
        val r = LastStation("knx", listOf("krrl")).restore(catalog)!!
        assertEquals(listOf("knx", "krrl"), r.ids)
        assertEquals(0, r.index)
    }

    @Test fun `an empty list restores the station alone`() {
        val r = LastStation("krrl", emptyList()).restore(catalog)!!
        assertEquals(listOf("krrl"), r.ids)
        assertEquals(0, r.index)
    }

    @Test fun `it is stored as text and read back`() {
        val s = LastStation("kiis", listOf("krrl", "kiis"))
        assertEquals(s, LastStation.decode(s.encode()))
    }

    @Test fun `nothing stored means nothing to restore`() {
        assertNull(LastStation.decode(null))
        assertNull(LastStation.decode(""))
    }

    @Test fun `very long lists are cut around the station`() {
        val ids = (1..2000).map { "s$it" }
        val s = LastStation("s1500", ids).trimmed()
        assertEquals(LastStation.MAX_LIST, s.playlist.size)
        assertEquals(true, "s1500" in s.playlist)
    }

    // ---- recordings play through the same session (ids "rec:<recording id>") and resume at their position

    @Test fun `recording ids are told apart from stations`() {
        assertEquals(true, MediaIds.isRecording(MediaIds.recording("r123")))
        assertEquals(false, MediaIds.isRecording("krrl"))
        assertEquals("r123", MediaIds.recordingId(MediaIds.recording("r123")))
        assertNull(MediaIds.recordingId("krrl"))
    }

    @Test fun `a recording comes back at the second where it was paused`() {
        val s = LastStation("rec:r2", listOf("rec:r1", "rec:r2"), positionMs = 83_000)
        val back = LastStation.decode(s.encode())!!
        assertEquals(83_000L, back.positionMs)
        assertEquals(s, back)
    }

    @Test fun `old saved values without a position still read`() =
        assertEquals(0L, LastStation.decode("kiis\nkrrl\nkiis")!!.positionMs)

    @Test fun `deleted recordings are skipped like stations that left the catalog`() {
        val r = LastStation("rec:r2", listOf("rec:r1", "rec:r2", "rec:r3")).restore(setOf("rec:r2", "rec:r3"))!!
        assertEquals(listOf("rec:r2", "rec:r3"), r.ids)
        assertEquals(0, r.index)
    }
}
