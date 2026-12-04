package app.smradio.lyrics

import app.smradio.playback.rec.Recording
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which saved recording a lyrics text can play its paragraphs from. */
class RecordingMatchTest {
    private fun rec(id: String, artist: String?, title: String, time: Long = 0, partial: Boolean = false, broken: Boolean = false, kind: String = "song") =
        Recording(id, "content://$id", "$id.aac", title, artist, timeMs = time, sizeBytes = 1, durationSec = 200, partial = partial, kind = kind, broken = broken)

    private val umbrella = Song("Rihanna", "Umbrella")

    @Test fun `the same song matches whatever the case and radio version`() =
        assertEquals("1", RecordingMatch.find(umbrella, listOf(rec("0", "Drake", "Nokia"), rec("1", "RIHANNA", "Umbrella (Radio Edit)")))?.id)

    @Test fun `an old recording without artist is read from its title`() =
        assertEquals("1", RecordingMatch.find(umbrella, listOf(rec("1", null, "Rihanna - Umbrella")))?.id)

    @Test fun `a whole recording wins over a newer one from the middle, then the newest`() {
        assertEquals("full", RecordingMatch.find(umbrella, listOf(rec("part", "Rihanna", "Umbrella", time = 9, partial = true), rec("full", "Rihanna", "Umbrella", time = 1)))?.id)
        assertEquals("new", RecordingMatch.find(umbrella, listOf(rec("old", "Rihanna", "Umbrella", time = 1), rec("new", "Rihanna", "Umbrella", time = 5)))?.id)
    }

    @Test fun `unreadable recordings and whole broadcasts do not count`() =
        assertNull(RecordingMatch.find(umbrella, listOf(rec("b", "Rihanna", "Umbrella", broken = true), rec("s", "Rihanna", "Umbrella", kind = "show"))))

    @Test fun `a text saved for the remix plays from a recording where the station named both artists`() {
        // D-125: "Ice Cube — Check Yo Self (Remix)" was starred, the recording is "Ice Cube / Das Efx — Check Yo Self"
        val saved = Song("Ice Cube", "Check Yo Self (Remix)")
        assertEquals("1", RecordingMatch.find(saved, listOf(rec("1", "Ice Cube / Das Efx", "Check Yo Self")))?.id)
    }

    @Test fun `co-artists written with an ampersand or a comma count as the first one`() {
        assertEquals("1", RecordingMatch.find(umbrella, listOf(rec("1", "Rihanna & Jay-Z", "Umbrella")))?.id)
        assertEquals("2", RecordingMatch.find(umbrella, listOf(rec("2", "Rihanna, Jay-Z", "Umbrella")))?.id)
    }

    @Test fun `another song of the same artist still does not match`() =
        assertNull(RecordingMatch.find(Song("Ice Cube", "It Was A Good Day"), listOf(rec("1", "Ice Cube / Das Efx", "Check Yo Self"))))
}
