package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lyrics the user starred: kept on the phone, found again by artist, title or words of the text. */
class SavedLyricsTest {
    private val umbrella = SavedLyrics.of(
        Song("Rihanna", "Umbrella", 275),
        Lyrics(listOf(LrcLine(20_000, "You have my heart"), LrcLine(24_500, "And we'll never be worlds apart")), "You have my heart", false),
        now = 100,
    )
    private val nokia = SavedLyrics.of(Song("Drake", "Nokia"), Lyrics(emptyList(), "Pick up the phone", false), now = 200)

    @Test fun `saved lyrics give back the same song and lines`() {
        assertEquals(Song("Rihanna", "Umbrella", 275), umbrella.song)
        assertEquals(LrcLine(24_500, "And we'll never be worlds apart"), umbrella.lyrics.lines[1])
        assertEquals("You have my heart", umbrella.lyrics.plain)
    }

    @Test fun `the same song saved twice has one key whatever the case and spaces`() =
        assertEquals(SavedLyrics.keyOf("Rihanna", "Umbrella"), SavedLyrics.keyOf(" rihanna ", "UMBRELLA"))

    @Test fun `without a query the newest come first`() =
        assertEquals(listOf("Nokia", "Umbrella"), SavedLyrics.filter(listOf(umbrella, nokia), "").map { it.title })

    @Test fun `the query matches artist, title and words of the text`() {
        assertEquals(listOf("Umbrella"), SavedLyrics.filter(listOf(umbrella, nokia), "rihanna").map { it.title })
        assertEquals(listOf("Nokia"), SavedLyrics.filter(listOf(umbrella, nokia), "nok").map { it.title })
        assertEquals(listOf("Umbrella"), SavedLyrics.filter(listOf(umbrella, nokia), "worlds apart").map { it.title })
        assertEquals(listOf("Nokia"), SavedLyrics.filter(listOf(umbrella, nokia), "phone drake").map { it.title })
    }

    @Test fun `own texts and texts of recordings are told apart`() {
        val both = listOf(umbrella, nokia.copy(auto = true))
        assertEquals(listOf("Umbrella"), SavedLyrics.filter(both, "", SavedLyrics.Whose.OWN).map { it.title })
        assertEquals(listOf("Nokia"), SavedLyrics.filter(both, "", SavedLyrics.Whose.RECORDED).map { it.title })
        assertEquals(2, SavedLyrics.filter(both, "", SavedLyrics.Whose.ALL).size)
    }

    @Test fun `the own text of a song wins over the one of a recording`() {
        val auto = umbrella.copy(key = "rihanna & jay-z|umbrella", artist = "Rihanna & Jay-Z", auto = true, savedAt = 900)
        assertEquals(umbrella, SavedLyrics.find(listOf(auto, umbrella), Song("Rihanna, Jay-Z", "Umbrella")))
        assertEquals(auto, SavedLyrics.find(listOf(auto), Song("Rihanna", "Umbrella")))
        assertEquals(null, SavedLyrics.own(listOf(auto), Song("Rihanna", "Umbrella")))
    }

    @Test fun `nothing matches, nothing shown`() = assertTrue(SavedLyrics.filter(listOf(umbrella, nokia), "zzz").isEmpty())
}
