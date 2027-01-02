package app.smradio.playback.rec

import app.smradio.playback.rec.RecPress.Decision
import app.smradio.playback.rec.RecPress.Input
import app.smradio.playback.rec.RecPress.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a press on REC does (docs/CONCEPT.md 5.9a). */
class RecPressTest {
    private val song = Mark(music = true, fromStart = true)
    private val songJoinedLate = Mark(music = true, fromStart = false)
    private val jingle = Mark(music = false, fromStart = true)

    private fun decide(
        current: Mark? = song,
        format: Boolean = true,
        audio: Boolean = true,
        continuous: Boolean = false,
        wholeOnly: Boolean = false,
        icy: Boolean = true,
        confirmed: Boolean = false,
        upcoming: Mark? = null,
        behind: Boolean = false,
    ) = RecPress.decide(Input(format, audio, continuous, wholeOnly, icy, current, confirmed, upcoming, behind))

    @Test fun `a song that is playing is recorded`() = assertEquals(Decision.RECORD, decide())

    @Test fun `unknown stream formats cannot be recorded`() = assertEquals(Decision.UNSUPPORTED, decide(format = false))

    @Test fun `nothing buffered yet means wait`() = assertEquals(Decision.NOT_READY, decide(audio = false))

    @Test fun `a jingle is not recorded on the first press`() = assertEquals(Decision.CONFIRM_JINGLE, decide(current = jingle))

    // the user hears a song the metadata calls a jingle: the human wins
    @Test fun `a confirmed press records even when the metadata says jingle`() =
        assertEquals(Decision.FORCE, decide(current = jingle, confirmed = true))

    @Test fun `whole-song mode waits for the next song when this one started before we joined`() =
        assertEquals(Decision.ARM, decide(current = songJoinedLate, wholeOnly = true))

    @Test fun `whole-song mode waits during a jingle`() = assertEquals(Decision.ARM, decide(current = jingle, wholeOnly = true))

    @Test fun `whole-song mode records a song that started inside the buffer`() =
        assertEquals(Decision.RECORD, decide(wholeOnly = true))

    // pressing REC again while waiting means "record now"; a jingle label must not block that
    @Test fun `a confirmed press in whole-song mode records at once`() =
        assertEquals(Decision.FORCE, decide(current = jingle, wholeOnly = true, confirmed = true))

    @Test fun `whole-song mode without titles records as usual`() =
        assertEquals(Decision.RECORD, decide(current = null, wholeOnly = true, icy = false))

    @Test fun `stations without titles are recorded from the current moment`() =
        assertEquals(Decision.RECORD, decide(current = null, icy = false))

    @Test fun `recording the air ignores song detection`() =
        assertEquals(Decision.RECORD, decide(current = null, continuous = true, wholeOnly = true))

    // ---- the station sends no names of songs: the start of the next one would never come (D-226)

    private val ownName = Mark(music = false, fromStart = false)

    @Test fun `a station that sent nothing has no song titles`() =
        assertTrue(RecPress.noSongTitles(marks = 0, only = null, heldMs = 0))

    @Test fun `the same name for minutes is not a song`() {
        assertFalse("an ad break", RecPress.noSongTitles(1, ownName, heldMs = 2 * 60_000L))
        assertTrue(RecPress.noSongTitles(1, ownName, heldMs = 3 * 60_000L))
        assertFalse("a long song", RecPress.noSongTitles(1, songJoinedLate, heldMs = 7 * 60_000L))
        assertTrue(RecPress.noSongTitles(1, songJoinedLate, heldMs = 8 * 60_000L))
    }

    @Test fun `a station whose titles have changed at least once sends them`() {
        assertFalse(RecPress.noSongTitles(2, null, heldMs = 60 * 60_000L))
        assertFalse("the older titles have left the buffer", RecPress.noSongTitles(1, jingle, heldMs = 60 * 60_000L))
    }

    // ---- when a running recording ends

    private val nextSong = Mark(music = true, fromStart = true)
    private val sameSongAfterReconnect = Mark(music = true, fromStart = false)

    @Test fun `a song recording ends at the next title of any kind`() {
        assertTrue(RecPress.stopsAt(RecPress.Kind.SONG, jingle))
        assertTrue(RecPress.stopsAt(RecPress.Kind.SONG, nextSong))
    }

    // the forced recording exists because the metadata is wrong, so jingle marks must not end it
    @Test fun `a forced recording ignores jingle marks and ends when the next song starts`() {
        assertFalse(RecPress.stopsAt(RecPress.Kind.UNTIL_NEXT_SONG, jingle))
        assertTrue(RecPress.stopsAt(RecPress.Kind.UNTIL_NEXT_SONG, nextSong))
    }

    @Test fun `a reconnect in the middle of a forced recording does not end it`() =
        assertFalse(RecPress.stopsAt(RecPress.Kind.UNTIL_NEXT_SONG, sameSongAfterReconnect))

    @Test fun `the air recording ignores titles`() {
        assertFalse(RecPress.stopsAt(RecPress.Kind.AIR, nextSong))
        assertFalse(RecPress.stopsAt(RecPress.Kind.AIR, jingle))
    }

    @Test fun `song recordings are limited to 20 minutes, the air to 3 hours`() {
        assertEquals(20 * 60_000L, RecPress.maxMs(RecPress.Kind.SONG))
        assertEquals(20 * 60_000L, RecPress.maxMs(RecPress.Kind.UNTIL_NEXT_SONG))
        assertEquals(3 * 60 * 60_000L, RecPress.maxMs(RecPress.Kind.AIR))
    }

    // ---- the next song is already downloaded but not heard yet (the listener is behind the live edge)
    // device log 2026-11-30 16:31: "Hollywood" arrived 15 s before the press, REC still waited for the song after it

    @Test fun `whole-song mode records the song already waiting in the buffer instead of the one after it`() =
        assertEquals(Decision.RECORD_UPCOMING, decide(current = jingle, wholeOnly = true, upcoming = nextSong))

    @Test fun `a press during a jingle records the song that follows it from its start`() =
        assertEquals(Decision.RECORD_UPCOMING, decide(current = jingle, upcoming = nextSong))

    @Test fun `an upcoming jingle does not count as the next song`() =
        assertEquals(Decision.ARM, decide(current = jingle, wholeOnly = true, upcoming = jingle))

    @Test fun `an upcoming mark without a known start does not count`() =
        assertEquals(Decision.ARM, decide(current = songJoinedLate, wholeOnly = true, upcoming = sameSongAfterReconnect))

    @Test fun `a song that is being heard from its start is recorded, not the upcoming one`() =
        assertEquals(Decision.RECORD, decide(current = song, wholeOnly = true, upcoming = nextSong))

    @Test fun `a confirmed press still records from the listening position`() =
        assertEquals(Decision.FORCE, decide(current = jingle, confirmed = true, upcoming = nextSong))

    // ---- D-282: REC is about the song that is heard, another one is never saved instead of it
    // the phone, 02.01: 11 minutes behind, "Masterboy" began before the station was switched on; REC saved "Тотал", not heard yet

    @Test fun `from the buffer a song without its beginning is not recorded, and the next one neither`() =
        assertEquals(Decision.NOT_WHOLE, decide(current = songJoinedLate, wholeOnly = true, upcoming = nextSong, behind = true))

    @Test fun `a second press takes the song that is heard from where the buffer has it`() =
        assertEquals(Decision.RECORD, decide(current = songJoinedLate, wholeOnly = true, upcoming = nextSong, behind = true, confirmed = true))

    @Test fun `from the buffer a jingle before a song is not a reason to save that song`() {
        assertEquals(Decision.NOT_A_SONG, decide(current = jingle, wholeOnly = true, upcoming = nextSong, behind = true))
        assertEquals("one song", Decision.NOT_A_SONG, decide(current = jingle, upcoming = nextSong, behind = true))
        assertEquals(Decision.FORCE, decide(current = jingle, wholeOnly = true, upcoming = nextSong, behind = true, confirmed = true))
    }

    @Test fun `from the buffer a whole song, the air and a part of a song are recorded as before`() {
        assertEquals(Decision.RECORD, decide(wholeOnly = true, upcoming = nextSong, behind = true))
        assertEquals(Decision.RECORD, decide(current = songJoinedLate, continuous = true, wholeOnly = true, upcoming = nextSong, behind = true))
        assertEquals(Decision.RECORD, decide(current = songJoinedLate, upcoming = nextSong, behind = true))
    }

    @Test fun `with nothing after it in the buffer the next song is still ahead of everybody`() =
        assertEquals(Decision.ARM, decide(current = songJoinedLate, wholeOnly = true, behind = true))

    @Test fun `what is said stays long enough to be read to its end`() {
        assertEquals(10_000L, RecPress.saidMs(12))
        assertTrue(RecPress.saidMs(80) >= 20_000L)
    }

    // ---- switching away while a song is being recorded: it is finished in the background (one at a time)

    @Test fun `a song keeps recording after a switch for what is left of its limit`() =
        assertEquals(20 * 60_000L - 90_000L, RecPress.afterSwitch(RecPress.Kind.SONG, backgroundBusy = false, elapsedMs = 90_000))

    @Test fun `the air keeps recording five more minutes after a switch`() =
        assertEquals(5 * 60_000L, RecPress.afterSwitch(RecPress.Kind.AIR, backgroundBusy = false, elapsedMs = 60_000))

    @Test fun `only one recording is finished in the background at a time`() =
        assertEquals(null, RecPress.afterSwitch(RecPress.Kind.SONG, backgroundBusy = true, elapsedMs = 1_000))

    @Test fun `a recording at its limit is not continued`() =
        assertEquals(null, RecPress.afterSwitch(RecPress.Kind.UNTIL_NEXT_SONG, backgroundBusy = false, elapsedMs = 20 * 60_000L))

    // the background connection starts with the title of the song that is still playing
    @Test fun `the first title of the background connection does not end the same song`() =
        assertFalse(RecPress.backgroundStops(RecPress.Kind.SONG, music = true, first = true, sameTitle = true))

    @Test fun `a new song on the background connection ends the recording`() {
        assertTrue(RecPress.backgroundStops(RecPress.Kind.SONG, music = true, first = true, sameTitle = false))
        assertTrue(RecPress.backgroundStops(RecPress.Kind.SONG, music = false, first = false, sameTitle = false))
        assertTrue(RecPress.backgroundStops(RecPress.Kind.UNTIL_NEXT_SONG, music = true, first = false, sameTitle = false))
    }

    @Test fun `in the background a forced recording still ignores jingles`() =
        assertFalse(RecPress.backgroundStops(RecPress.Kind.UNTIL_NEXT_SONG, music = false, first = false, sameTitle = false))

    @Test fun `the air in the background ignores titles`() =
        assertFalse(RecPress.backgroundStops(RecPress.Kind.AIR, music = true, first = false, sameTitle = false))

    // back on the station whose song is finishing in the background: REC is the way to stop it
    @Test fun `REC on the station of a background recording stops that recording`() =
        assertTrue(RecPress.stopsBackground(currentStation = "real", backgroundStation = "real", recordingHere = false))

    @Test fun `REC on another station does not touch the background recording`() =
        assertFalse(RecPress.stopsBackground(currentStation = "power", backgroundStation = "real", recordingHere = false))

    @Test fun `without a background recording REC records as usual`() =
        assertFalse(RecPress.stopsBackground(currentStation = "real", backgroundStation = null, recordingHere = false))

    @Test fun `a recording running here is stopped first`() =
        assertFalse(RecPress.stopsBackground(currentStation = "real", backgroundStation = "real", recordingHere = true))

    @Test fun `an unknown station never matches`() =
        assertFalse(RecPress.stopsBackground(currentStation = null, backgroundStation = null, recordingHere = false))

    // D-136: the station sent no title for the next songs, and a whole-song recording ran on for three songs

    @Test fun `a song recording stops when it is clearly longer than the song`() {
        assertTrue(RecPress.overrun(RecPress.Kind.SONG, audioMs = 4 * 60_000L + 31_000, expectedMs = 4 * 60_000L))
        assertFalse(RecPress.overrun(RecPress.Kind.SONG, audioMs = 4 * 60_000L + 20_000, expectedMs = 4 * 60_000L))
    }

    @Test fun `without a known length only the next title or the 20 minute limit ends it`() =
        assertFalse(RecPress.overrun(RecPress.Kind.SONG, audioMs = 15 * 60_000L, expectedMs = null))

    @Test fun `recordings started in the middle and air recordings are not cut by length`() {
        assertFalse(RecPress.overrun(RecPress.Kind.UNTIL_NEXT_SONG, audioMs = 10 * 60_000L, expectedMs = 60_000L))
        assertFalse(RecPress.overrun(RecPress.Kind.AIR, audioMs = 10 * 60_000L, expectedMs = 60_000L))
    }

    @Test fun `what is said before a switch is what the switch does`() {
        val air = RecPress.Kind.AIR; val song = RecPress.Kind.SONG
        assertEquals(RecPress.Switched.SONG_GOES_ON, RecPress.switched(song, backgroundBusy = false, elapsedMs = 1_000, ownConnection = true))
        assertEquals(RecPress.Switched.AIR_GOES_ON, RecPress.switched(air, backgroundBusy = false, elapsedMs = 1_000, ownConnection = true))
        assertEquals("HLS", RecPress.Switched.SAVED_NOW, RecPress.switched(song, backgroundBusy = false, elapsedMs = 1_000, ownConnection = false))
        assertEquals("another one is being finished", RecPress.Switched.SAVED_NOW, RecPress.switched(air, backgroundBusy = true, elapsedMs = 1_000, ownConnection = true))
    }
}
