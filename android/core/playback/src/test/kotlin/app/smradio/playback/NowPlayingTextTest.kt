package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** The two lines of the notification player: the song and who sings it when the station tells, else the station. */
class NowPlayingTextTest {
    @Test fun `a song on the air — artist and title on top, the station below`() =
        assertEquals(NowPlayingText("Kendrick Lamar — Tv Off", "REAL 92.3"), NowPlayingText.of("Kendrick Lamar - Tv Off", "REAL 92.3", "92.3 FM · Hip-Hop"))

    @Test fun `no song — the station on top and its frequency and genre below, not the name twice`() =
        assertEquals(NowPlayingText("REAL 92.3", "92.3 FM · Hip-Hop"), NowPlayingText.of(null, "REAL 92.3", "92.3 FM · Hip-Hop"))

    @Test fun `no song and nothing about the station — ON AIR below`() =
        assertEquals(NowPlayingText("Маруся ФМ", "ON AIR"), NowPlayingText.of(null, "Маруся ФМ", ""))

    @Test fun `a title without an artist stays as it came`() =
        assertEquals(NowPlayingText("Volgodonsk", "Маруся ФМ"), NowPlayingText.of("Volgodonsk", "Маруся ФМ", null))
}
