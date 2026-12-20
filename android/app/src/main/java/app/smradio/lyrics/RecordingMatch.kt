package app.smradio.lyrics

import app.smradio.playback.rec.Recording

/**
 * The saved recording of a song, to play paragraphs of its lyrics from. Names are compared loosely
 * ([SongMatch.sameWords]): a text may be saved for the remix, while the words are the same song (D-125). A whole recording is better than a newer
 * one saved from the middle; among equals the newest. Unreadable files and whole broadcasts are left out.
 */
object RecordingMatch {
    fun find(song: Song, recordings: List<Recording>): Recording? {
        val want = SongMatch.sameWords(song)
        return recordings
            .filter { !it.broken && it.kind == "song" }
            .filter { r -> TrackName.of(r.artist, r.title, r.durationSec)?.let(SongMatch::sameWords) == want }
            .sortedWith(compareBy<Recording> { it.partial }.thenByDescending { it.timeMs })
            .firstOrNull()
    }
}
