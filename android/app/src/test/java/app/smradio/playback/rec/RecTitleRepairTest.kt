package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Recordings saved before junk titles were filtered (D-087) still show the JSON a station sent as their name
 * ("{"status":1,...}", ВИА СССР). The index gets an ordinary name instead (D-127); the file stays as it is.
 */
class RecTitleRepairTest {
    private fun rec(title: String, artist: String? = null) =
        Recording("1", "content://1", "x.aac", title, artist, stationName = "ВИА СССР", timeMs = 1000, sizeBytes = 1, durationSec = 60)

    private val label: (Long) -> String = { "Запись с 14:20" }

    @Test fun `a JSON title becomes an ordinary recording name`() {
        val fixed = RecTitleRepair.repair(rec("""{"status":1,"message":"Ok","result":"Ok","errorCode":0} 0"""), label)
        assertEquals("Запись с 14:20", fixed?.title)
        assertNull(fixed?.artist)
    }

    @Test fun `a junk artist goes away, a real title stays`() {
        val fixed = RecTitleRepair.repair(rec("Песняры", artist = "{\"status\":1}"), label)
        assertEquals("Песняры", fixed?.title)
        assertNull(fixed?.artist)
    }

    @Test fun `the artist inside the title goes, the file keeps its name`() {
        val old = rec("KAZKA - Plakala", artist = "KAZKA")
        assertEquals(old.copy(title = "Plakala"), RecTitleRepair.once(old))
        val fine = rec("Duran Duran", artist = "Duran Duran")
        assertEquals(fine, RecTitleRepair.once(fine))
    }

    @Test fun `a good recording is left alone`() =
        assertNull(RecTitleRepair.repair(rec("Check Yo Self", artist = "Ice Cube"), label))
}
