package app.smradio.ui

import app.smradio.lyrics.Song
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import app.smradio.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What sounds now: a saved recording that plays takes the lyrics and the bottom controls from the radio. */
class NowPlayingTest {
    private fun rec(id: String = "r1", partial: Boolean = false, station: String = "POWER 106") = Recording(
        id = id, uri = "content://x/$id", fileName = "$id.m4a", title = "Stay", artist = "Sash!",
        stationName = station, timeMs = 0, sizeBytes = 1, durationSec = 195, partial = partial,
    )

    private val radioSong = Song("Radio", "Song", 200)
    private val radio: () -> Pair<Song?, Long?> = { radioSong to 42_000L }

    @Test fun `the playing recording is found by its id`() {
        val list = listOf(rec("a"), rec("b"))
        assertEquals("b", NowPlaying.recording(RecPlayState(id = "b"), list)?.id)
        assertNull(NowPlaying.recording(RecPlayState(id = null), list))
        assertNull(NowPlaying.recording(RecPlayState(id = "gone"), list))
    }

    @Test fun `without a recording the song is the radio one`() {
        assertEquals(radioSong, NowPlaying.song(null, radio))
        assertEquals(42_000L, NowPlaying.position(null, RecPlayState(), radio))
    }

    @Test fun `a whole recording gives its song with the length and its position`() {
        val notAsked: () -> Pair<Song?, Long?> = { error("the radio is not asked while a recording plays") }
        assertEquals(Song("Sash!", "Stay", 195), NowPlaying.song(rec(), notAsked))
        assertEquals(61_500L, NowPlaying.position(rec(), RecPlayState(id = "r1", posMs = 61_500), notAsked))
    }

    @Test fun `a recording saved from the middle has no length and no position`() {
        assertEquals(Song("Sash!", "Stay", null), NowPlaying.song(rec(partial = true), radio))
        assertNull(NowPlaying.position(rec(partial = true), RecPlayState(id = "r1", posMs = 61_500), radio))
    }

    @Test fun `a recording from the middle has a position once the listener has shown the place`() =
        assertEquals(61_500L, NowPlaying.position(rec(partial = true), RecPlayState(id = "r1", posMs = 61_500), radio, placed = true))

    @Test fun `the song of a read text is the one that sounds, however its name is written`() {
        assertTrue(NowPlaying.sounds(Song("MACAN, Баста", "Song", 180), Song("MACAN/БАСТА", "Song")))
        assertFalse(NowPlaying.sounds(Song("MACAN", "Song"), Song("MACAN", "Another")))
        assertFalse(NowPlaying.sounds(null, Song("MACAN", "Song")))
        assertFalse(NowPlaying.sounds(Song("MACAN", "Song"), null))
    }

    @Test fun `playing follows the recording or the radio`() {
        val ui = PlayerUi(isPlaying = true)
        assertTrue(NowPlaying.playing(null, RecPlayState(playing = false), ui))
        assertFalse(NowPlaying.playing(rec(), RecPlayState(id = "r1", playing = false), ui))
    }

    @Test fun `without a recording the panel shows the radio as it is`() {
        val ui = PlayerUi(stationId = "kpwr", track = "Radio - Song", isPlaying = true)
        assertSame(ui, NowPlaying.shown(ui, null, RecPlayState(), "ЗАПИСЬ", "ФАЙЛ", null))
    }

    @Test fun `a recording takes over the panel`() {
        val ui = PlayerUi(stationId = "kpwr", track = "Radio - Song", buffering = true, failed = true, behindSec = 30)
        val shown = NowPlaying.shown(ui, rec(), RecPlayState(id = "r1", playing = true), "ЗАПИСЬ", "ФАЙЛ", null)
        assertEquals(
            PlayerUi(
                stationId = "kpwr", stationName = "ЗАПИСЬ · POWER 106", track = "Sash! — Stay", isPlaying = true,
                info = UiText.Raw("ФАЙЛ"), fromRecording = true,
            ),
            shown,
        )
    }

    @Test fun `a recording without a station or an artist and with an error`() {
        val bare = rec(station = "").copy(artist = null)
        val shown = NowPlaying.shown(PlayerUi(), bare, RecPlayState(id = "r1"), "ЗАПИСЬ", "ФАЙЛ", "нет файла")
        assertEquals("rec", shown.stationId)
        assertEquals("ЗАПИСЬ", shown.stationName)
        assertEquals("нет файла", shown.track)
        assertEquals("Stay", NowPlaying.shown(PlayerUi(), bare, RecPlayState(id = "r1"), "ЗАПИСЬ", "ФАЙЛ", null).track)
    }
}
