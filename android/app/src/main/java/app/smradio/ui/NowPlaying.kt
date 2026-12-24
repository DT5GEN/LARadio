package app.smradio.ui

import app.smradio.lyrics.Song
import app.smradio.lyrics.SongMatch
import app.smradio.lyrics.TrackName
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import app.smradio.text.UiText

/**
 * What sounds now: while a saved recording plays, the lyrics page and the bottom controls belong to it,
 * otherwise to the radio. The radio song is asked only when no recording plays.
 */
internal object NowPlaying {
    fun recording(play: RecPlayState, recordings: List<Recording>): Recording? =
        play.id?.let { id -> recordings.find { it.id == id } }

    /** a recording saved from the middle has no known length: the lyrics are not matched by it */
    fun song(rec: Recording?, radio: () -> Pair<Song?, Long?>): Song? =
        if (rec != null) TrackName.of(rec.artist, rec.title, rec.durationSec.takeIf { !rec.partial }) else radio().first

    /**
     * where the listener is in the song; a recording saved from the middle cannot say until the listener has shown the
     * place ([placed]: its offset to the text is kept)
     */
    fun position(rec: Recording?, play: RecPlayState, radio: () -> Pair<Song?, Long?>, placed: Boolean = false): Long? =
        if (rec != null) play.posMs.toLong().takeIf { !rec.partial || placed } else radio().second

    /** is the [read] text of the song that sounds [now] */
    fun sounds(read: Song?, now: Song?): Boolean = read != null && now != null && SongMatch.same(read) == SongMatch.same(now)

    fun playing(rec: Recording?, play: RecPlayState, ui: PlayerUi): Boolean =
        if (rec != null) play.playing else ui.isPlaying

    /** the panel: the radio as it is, or the recording in its place ([source], [info], [error] are ready texts) */
    fun shown(ui: PlayerUi, rec: Recording?, play: RecPlayState, source: String, info: String, error: String?): PlayerUi =
        if (rec == null) ui else ui.copy(
            stationId = ui.stationId ?: "rec",
            stationName = source + rec.stationName.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(),
            track = error ?: ((rec.artist?.let { "$it — " } ?: "") + rec.title),
            isPlaying = play.playing, buffering = false, failed = false, reconnecting = false, offline = false,
            info = UiText.Raw(info), behindSec = 0, fromRecording = true,
        )
}
