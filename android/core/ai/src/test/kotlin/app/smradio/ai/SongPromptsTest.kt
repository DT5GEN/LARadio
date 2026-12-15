package app.smradio.ai

import app.smradio.lyrics.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the app asks about a song: in the reader's language, with the lyrics cut to a sane size. */
class SongPromptsTest {
    private val song = Song("Rihanna", "Umbrella")

    @Test fun `a known language is named, an unknown one falls back to Russian`() {
        assertEquals("German", SongPrompts.languageName("de"))
        assertEquals("Russian", SongPrompts.languageName("xx"))
    }

    @Test fun `the meaning asks for plain prose, the analysis for sourced sections`() {
        val gist = SongPrompts.system(SongPrompts.Kind.GIST, "en")
        val deep = SongPrompts.system(SongPrompts.Kind.DEEP, "en")
        assertTrue(gist.contains("Answer in English only"))
        assertFalse(gist.contains("## "))
        assertTrue(deep.contains("Answer in English only"))
        assertTrue(deep.contains("## What the author said"))
        assertTrue(deep.contains("## Interpretation"))
    }

    @Test fun `without lyrics only the song is named`() {
        assertEquals("Song: \"Umbrella\" by Rihanna.", SongPrompts.user(song, null))
        assertEquals("Song: \"Umbrella\" by Rihanna.", SongPrompts.user(song, "  \n "))
    }

    @Test fun `lyrics go along trimmed`() =
        assertEquals("Song: \"Umbrella\" by Rihanna.\n\nLyrics (for reference):\nYou have my heart", SongPrompts.user(song, "  You have my heart\n"))

    @Test fun `long lyrics are cut and the cut is marked`() {
        val user = SongPrompts.user(song, "a".repeat(SongPrompts.MAX_LYRICS + 100))
        assertTrue(user.endsWith("a".repeat(SongPrompts.MAX_LYRICS) + "\n…"))
        assertFalse(user.contains("a".repeat(SongPrompts.MAX_LYRICS + 1)))
    }

    @Test fun `the kinds keep the ids the saved notes use`() =
        assertEquals(listOf("gist", "deep"), SongPrompts.Kind.entries.map { it.id })
}
