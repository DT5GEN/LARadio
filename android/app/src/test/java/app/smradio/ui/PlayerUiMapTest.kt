package app.smradio.ui

import app.smradio.playback.OfflineOffer
import app.smradio.R
import app.smradio.playback.PlaybackService
import app.smradio.playback.SessionExtras
import app.smradio.playback.rec.AirStream
import app.smradio.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the player bar shows for a given state of the media session. */
class PlayerUiMapTest {
    private fun ui(s: SessionSnapshot, x: SessionExtras = SessionExtras(), off: Boolean = false) = PlayerUiMap.ui(s, x, off, 0, 0)

    @Test fun `the radio shows the station from its item and the song from the stream`() {
        val u = ui(SessionSnapshot(mediaId = "kroq", itemTitle = "KROQ", title = "Song for the notification"), SessionExtras(track = "A - B"))
        assertEquals("KROQ", u.stationName)
        assertEquals("A - B", u.track)
    }

    @Test fun `a song equal to the station name is not shown twice`() {
        assertNull(ui(SessionSnapshot(mediaId = "kroq", itemTitle = "KROQ"), SessionExtras(track = "KROQ")).track)
    }

    @Test fun `a recording shows its artist as the station and its title as the song`() {
        val s = SessionSnapshot(mediaId = "rec:7", title = "Tom and Jerry", artist = "KROQ", isPlaying = true, positionMs = 1500, durationMs = 180_000)
        val u = ui(s)
        assertEquals("KROQ", u.stationName)
        assertEquals("Tom and Jerry", u.track)
        val r = PlayerUiMap.recPlay(s)
        assertEquals("7", r.id)
        assertEquals(1500, r.posMs)
        assertEquals(180_000, r.durMs)
        assertTrue(r.playing)
    }

    @Test fun `the radio has no recording state`() {
        assertNull(PlayerUiMap.recPlay(SessionSnapshot(mediaId = "kroq")).id)
    }

    @Test fun `a player error of a recording becomes its message`() {
        val r = PlayerUiMap.recPlay(SessionSnapshot(mediaId = "rec:7", error = "ERROR_CODE_IO_FILE_NOT_FOUND"))
        assertEquals(UiText.res(R.string.rec_play_error, "ERROR_CODE_IO_FILE_NOT_FOUND"), r.error)
    }

    @Test fun `why a file of the listener's own does not play is said in words`() {
        fun why(code: String) = PlayerUiMap.recPlay(SessionSnapshot(mediaId = "rec:open-1", error = code)).error
        for (c in listOf("ERROR_CODE_IO_NO_PERMISSION", "ERROR_CODE_IO_FILE_NOT_FOUND", "ERROR_CODE_IO_UNSPECIFIED")) assertEquals(c, UiText.res(R.string.file_lost), why(c))
        for (c in listOf("ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED", "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED")) assertEquals(c, UiText.res(R.string.file_unread), why(c))
    }

    @Test fun `buffering, reconnecting and offline count only while it should play`() {
        val paused = SessionSnapshot(mediaId = "a", buffering = true)
        assertFalse(ui(paused, SessionExtras(status = PlaybackService.STATUS_OFFLINE)).buffering)
        assertFalse(ui(paused, SessionExtras(status = PlaybackService.STATUS_OFFLINE)).offline)
        val wants = paused.copy(playWhenReady = true)
        assertTrue(ui(wants).buffering)
        assertTrue(ui(wants, SessionExtras(status = PlaybackService.STATUS_RECONNECTING)).reconnecting)
        assertTrue(ui(wants, SessionExtras(status = PlaybackService.STATUS_OFFLINE)).offline)
    }

    @Test fun `failed marks only the station of the error`() {
        assertTrue(ui(SessionSnapshot(mediaId = "a"), SessionExtras(errorStationId = "a")).failed)
        assertFalse(ui(SessionSnapshot(mediaId = "b"), SessionExtras(errorStationId = "a")).failed)
    }

    @Test fun `off is the radio's only`() {
        assertTrue(ui(SessionSnapshot(mediaId = "a"), off = true).off)
        assertFalse(ui(SessionSnapshot(mediaId = "rec:1"), off = true).off)
    }

    @Test fun `the stream line is the bitrate and the format`() {
        assertEquals(
            UiText.Join(listOf(UiText.Raw("128K"), UiText.Raw("AAC")), " · "),
            PlayerUiMap.streamInfo(SessionExtras(kbps = 128, format = "aac")),
        )
        assertEquals(UiText.Join(emptyList(), " · "), PlayerUiMap.streamInfo(SessionExtras()))
    }

    @Test fun `the real codec comes before the listed format, hls is no codec`() {
        val x = SessionExtras(track = "Song")
        assertEquals(SessionExtras(track = "Song", kbps = 64, format = "AAC"), x.with(AirStream("AAC", 64), "hls"))
        assertEquals("not connected yet", SessionExtras(track = "Song", kbps = 128, format = "mp3"), x.with(AirStream("", 128), "mp3"))
    }

    @Test fun `what is offered without the network comes through the session`() {
        for (o in OfflineOffer.Offer.entries) assertEquals(o, ui(SessionSnapshot(mediaId = "a"), SessionExtras(offer = o)).offer)
    }
}
